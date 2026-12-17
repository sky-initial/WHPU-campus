package com.zzupocket.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 应用内 APK 下载与系统安装器拉起工具。
 *
 * - 将安装包下载到应用私有 `cacheDir/updates/`，下载前写 `.part` 临时文件，校验 ZIP/APK 头与大小后原子改名；
 * - 通过 `FileProvider` 授权只读 URI 给系统包安装器；
 * - 未授予「安装未知应用」权限时直接跳转本应用的授权设置页。
 */
object AppUpdateInstaller {

    enum class InstallLaunchResult {
        LAUNCHED,
        NEEDS_PERMISSION,
        FAILED,
    }

    private val downloadHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun updatesDir(context: Context): File = File(context.cacheDir, "updates").apply { mkdirs() }

    internal fun safeApkFileName(version: String): String {
        val clean = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "latest" }
        return "WHPU-Pocket-$clean.apk"
    }

    fun targetApkFile(context: Context, version: String): File =
        File(updatesDir(context), safeApkFileName(version))

    /** 校验文件是否存在、非空、符合 APK(ZIP) 魔数，且在已知大小时长度一致 */
    internal fun isValidApkFile(file: File, expectedSizeBytes: Long? = null): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        if (expectedSizeBytes != null && expectedSizeBytes > 0L && file.length() != expectedSizeBytes) {
            return false
        }
        val header = ByteArray(4)
        val read = runCatching { FileInputStream(file).use { it.read(header) } }.getOrDefault(0)
        return read == 4 &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    internal fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    /**
     * 流式下载 APK 到私有缓存目录；若同版本完整 APK 已在本地缓存则直接复用。
     */
    suspend fun downloadApk(
        context: Context,
        release: AppRelease,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File {
        val url = release.downloadUrl?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("该版本未附带可下载的 APK 安装包")

        val dir = updatesDir(context)
        val finalFile = File(dir, safeApkFileName(release.version))
        if (isValidApkFile(finalFile, release.apkSizeBytes)) {
            val size = finalFile.length()
            onProgress(size, size)
            return finalFile
        }

        // 清理旧版本残留安装包，避免占用缓存空间
        dir.listFiles()?.forEach { f ->
            if (f.name != finalFile.name) runCatching { f.delete() }
        }

        val partFile = File(dir, "${finalFile.name}.part")
        if (partFile.exists()) runCatching { partFile.delete() }

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "WHPU-Pocket")
            .header("Accept", "application/octet-stream")
            .build()

        val call = downloadHttp.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("下载请求失败（HTTP ${response.code}）")
                }
                val body = response.body ?: throw IllegalStateException("服务器未返回安装包内容")
                val headerLen = body.contentLength()
                val totalBytes = when {
                    headerLen > 0L -> headerLen
                    (release.apkSizeBytes ?: 0L) > 0L -> release.apkSizeBytes!!
                    else -> -1L
                }
                onProgress(0L, totalBytes)

                val buffer = ByteArray(16 * 1024)
                var downloaded = 0L
                var lastEmitTime = 0L
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            output.write(buffer, 0, count)
                            downloaded += count
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 100L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmitTime = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                val expected = when {
                    headerLen > 0L -> headerLen
                    (release.apkSizeBytes ?: 0L) > 0L -> release.apkSizeBytes
                    else -> null
                }
                if (!isValidApkFile(partFile, expected)) {
                    runCatching { partFile.delete() }
                    throw IllegalStateException("下载的安装包不完整或格式异常，请重试")
                }
                if (finalFile.exists()) runCatching { finalFile.delete() }
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    runCatching { partFile.delete() }
                }
                val finalSize = finalFile.length()
                onProgress(finalSize, finalSize)
                return finalFile
            }
        } catch (ce: CancellationException) {
            call.cancel()
            runCatching { partFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** 拉起系统安装器安装已下载的 APK */
    fun launchInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!isValidApkFile(apkFile)) return InstallLaunchResult.FAILED
        if (!canInstallPackages(context)) {
            openInstallPermissionSettings(context)
            return InstallLaunchResult.NEEDS_PERMISSION
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            InstallLaunchResult.LAUNCHED
        }.getOrDefault(InstallLaunchResult.FAILED)
    }
}
