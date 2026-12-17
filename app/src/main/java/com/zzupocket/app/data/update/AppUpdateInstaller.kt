package com.zzupocket.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 应用内 APK 下载与系统安装器拉起工具。
 *
 * - 支持国内加速镜像 + GitHub 直连多线路自动回退；
 * - 将安装包下载到应用私有 `cacheDir/updates/`，下载前写 `.part` 临时文件；
 * - 校验 APK(ZIP) 魔数、文件大小与 SHA-256（若提供），防止第三方镜像返回异常页面或被篡改；
 * - 通过 `FileProvider` 授权只读 URI 给系统包安装器。
 */
object AppUpdateInstaller {

    enum class InstallLaunchResult {
        LAUNCHED,
        NEEDS_PERMISSION,
        FAILED,
    }

    internal data class DownloadCandidate(
        val label: String,
        val url: String,
        val isMirror: Boolean,
    )

    private val downloadHttp = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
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

    /** 构造按优先级排列的下载线路（镜像加速 + GitHub 直连兜底） */
    internal fun buildDownloadCandidates(
        release: AppRelease,
        preferMirror: Boolean = true,
    ): List<DownloadCandidate> {
        val directUrl = release.downloadUrl?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: return emptyList()
        val direct = DownloadCandidate(label = "GitHub 直连", url = directUrl, isMirror = false)
        val mirrors = AppReleaseClient.normalizeMirrors(release.mirrors).mapNotNull { prefix ->
            val host = prefix.toHttpUrlOrNull()?.host ?: return@mapNotNull null
            DownloadCandidate(
                label = "镜像加速 ($host)",
                url = "$prefix$directUrl",
                isMirror = true,
            )
        }
        return if (preferMirror) mirrors + direct else listOf(direct) + mirrors
    }

    internal fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02X".format(it) }
    }

    /** 校验文件是否存在、非空、符合 APK(ZIP) 魔数，且在已知大小/SHA-256 时完全一致 */
    internal fun isValidApkFile(
        file: File,
        expectedSizeBytes: Long? = null,
        expectedSha256: String? = null,
    ): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        if (expectedSizeBytes != null && expectedSizeBytes > 0L && file.length() != expectedSizeBytes) {
            return false
        }
        val header = ByteArray(4)
        val read = runCatching { FileInputStream(file).use { it.read(header) } }.getOrDefault(0)
        val hasZipMagic = read == 4 &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
        if (!hasZipMagic) return false
        val expectedHash = AppReleaseClient.normalizeSha256(expectedSha256)
        if (expectedHash != null) {
            val actualHash = runCatching { sha256Hex(file) }.getOrNull() ?: return false
            if (!actualHash.equals(expectedHash, ignoreCase = true)) return false
        }
        return true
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
     * 按多线路顺序流式下载 APK 到私有缓存目录；若同版本完整 APK 已在本地缓存且校验通过则直接复用。
     */
    suspend fun downloadApk(
        context: Context,
        release: AppRelease,
        preferMirror: Boolean = true,
        onProgress: (downloadedBytes: Long, totalBytes: Long, sourceLabel: String) -> Unit,
    ): File {
        val candidates = buildDownloadCandidates(release, preferMirror)
        if (candidates.isEmpty()) {
            throw IllegalStateException("该版本未附带可下载的 APK 安装包")
        }

        val dir = updatesDir(context)
        val finalFile = File(dir, safeApkFileName(release.version))
        if (isValidApkFile(finalFile, release.apkSizeBytes, release.apkSha256)) {
            val size = finalFile.length()
            onProgress(size, size, "本地缓存")
            return finalFile
        }

        // 清理旧版本残留安装包，避免占用缓存空间
        dir.listFiles()?.forEach { f ->
            if (f.name != finalFile.name) runCatching { f.delete() }
        }

        val partFile = File(dir, "${finalFile.name}.part")
        var lastError: Throwable? = null

        for (candidate in candidates) {
            currentCoroutineContext().ensureActive()
            if (partFile.exists()) runCatching { partFile.delete() }
            onProgress(0L, release.apkSizeBytes ?: -1L, candidate.label)
            try {
                downloadSingleRoute(candidate, release, partFile, finalFile, onProgress)
                return finalFile
            } catch (ce: CancellationException) {
                runCatching { partFile.delete() }
                throw ce
            } catch (t: Throwable) {
                runCatching { partFile.delete() }
                lastError = t
            }
        }

        throw IllegalStateException(
            lastError?.message?.takeIf { it.isNotBlank() }
                ?: "多条下载线路均失败，请稍后重试或打开发布页手动下载",
            lastError,
        )
    }

    private suspend fun downloadSingleRoute(
        candidate: DownloadCandidate,
        release: AppRelease,
        partFile: File,
        finalFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long, sourceLabel: String) -> Unit,
    ) {
        val request = Request.Builder()
            .url(candidate.url)
            .header("User-Agent", "WHPU-Pocket")
            .header("Accept", "application/octet-stream")
            .build()

        val call = downloadHttp.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("${candidate.label} 返回 HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("${candidate.label} 未返回安装包内容")
                val headerLen = body.contentLength()
                val totalBytes = when {
                    headerLen > 0L -> headerLen
                    (release.apkSizeBytes ?: 0L) > 0L -> release.apkSizeBytes!!
                    else -> -1L
                }
                onProgress(0L, totalBytes, candidate.label)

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
                                onProgress(downloaded, totalBytes, candidate.label)
                            }
                        }
                        output.flush()
                    }
                }

                val expectedSize = when {
                    (release.apkSizeBytes ?: 0L) > 0L -> release.apkSizeBytes
                    headerLen > 0L -> headerLen
                    else -> null
                }
                if (!isValidApkFile(partFile, expectedSize, release.apkSha256)) {
                    throw IllegalStateException("${candidate.label} 安装包校验未通过，已切换线路")
                }
                if (finalFile.exists()) runCatching { finalFile.delete() }
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    runCatching { partFile.delete() }
                }
                val finalSize = finalFile.length()
                onProgress(finalSize, finalSize, candidate.label)
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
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
