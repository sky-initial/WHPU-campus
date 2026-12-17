package com.zzupocket.app.data.update

import android.content.Context
import com.zzupocket.app.core.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 一次可用的「新版本」信息。字段全部来自 GitHub Releases 的 latest 接口：
 *
 *  · [version] —— tag 去掉 v/V 前缀后的主版本（与本地 versionName 同口径比较）；
 *  · [notes]   —— release body，就是发布时写的更新说明；
 *  · [pageUrl] —— release 页（浏览器兜底入口）；
 *  · [downloadUrl] —— assets 里第一个 .apk 的直链；
 *  · [apkName] / [apkSizeBytes] / [apkSha256] —— APK 附件名称、大小与 SHA-256 校验值；
 *  · [mirrors] —— 优先尝试的国内加速镜像前缀列表（可随 `release/latest.json` 动态调整）。
 */
data class AppRelease(
    val version: String,
    val notes: String,
    val pageUrl: String,
    val downloadUrl: String?,
    val apkName: String? = null,
    val apkSizeBytes: Long? = null,
    val apkSha256: String? = null,
    val mirrors: List<String> = AppReleaseClient.DEFAULT_DOWNLOAD_MIRRORS,
)

/**
 * 检测更新的纯逻辑（有单测，见 AppUpdateTest）。
 *
 * 版本比较刻意用 **versionName 语义比较**而不是 versionCode：
 * versionCode 是构建期间的数字，远端 release 只有 tag/versionName，
 * 用同一口径即可；激进用户从 0.32.4 direct 跳 0.33.0 也天然正确。
 */
object AppUpdate {

    /**
     * 一次 release 到另一个 release 的比较：1 = a 更新，0 = 相同，-1 = a 更旧。
     *
     * 口径（对 AppUpdateTest 承诺）：
     *  · 前缀 v/V 自动剥掉；每段只取**开头连续数字**当值（"0-rc1" 当 0），非法段当 0；
     *  · 数字段严格相等时，走**预发后缀规则**：无后缀（正式版）比带后缀新 ——
     *    `0.33.0-rc1 < 0.33.0`，这对装机了 rc 的用户意味着：正式版发布后红点会亮；
     *  · 两个都带后缀（rc 之间）比后缀里的数字（rc2 > rc1）。
     */
    fun compareVersions(a: String?, b: String?): Int {
        fun parts(v: String?): Pair<List<Int>, String?> {
            if (v == null) return emptyList<Int>() to null
            val s = v.trim().removePrefix("v").removePrefix("V")
            val digits = Regex("^\\d+(?:\\.\\d+)*").find(s)?.value
            val core = digits ?: ""
            val suffix = if (core.length < s.length) s.drop(core.length).trim() else null
            val nums = core.split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
                .takeIf { core.isNotEmpty() } ?: emptyList()
            return nums to suffix
        }
        val (left, leftSuffix) = parts(a)
        val (right, rightSuffix) = parts(b)
        val n = maxOf(left.size, right.size)
        for (i in 0 until n) {
            val x = left.getOrElse(i) { 0 }
            val y = right.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y).coerceIn(-1, 1)
        }
        // 数字打平：预发后缀定先后 —— 正式 > 预发；rc 之间比后缀数字
        if (leftSuffix != rightSuffix) {
            if (leftSuffix == null) return 1
            if (rightSuffix == null) return -1
            fun tail(s: String): Int =
                Regex("\\d+").find(s)?.value?.toIntOrNull() ?: 0
            return tail(leftSuffix).compareTo(tail(rightSuffix)).coerceIn(-1, 1)
        }
        return 0
    }

    /**
     * 红点 = 远端有比本地**新**的版本，且不是用户已经点过「不再提醒」的那一个。
     * 屏蔽只认具体版本：之后出了更新的版本，仍然会提醒 —— 所以这里只判不等。
     */
    fun shouldShowDot(current: String?, latest: String?, muted: String?): Boolean =
        latest != null &&
            compareVersions(latest, current) > 0 &&
            (muted == null || compareVersions(latest, muted) != 0)

    /** 本机 versionName；读不到（理论不可能）返回空串，红点判定的所有比较都按「最旧」处理 */
    fun localVersion(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: ""
}

/**
 * 版本信息多源只读拉取：
 * 1. 优先从国内可达的 jsDelivr CDN / raw 镜像读取仓库根目录 `release/latest.json`（避免校园网共用出口 IP 触发 GitHub API 60次/小时限流）；
 * 2. 若镜像均不可达，自动回退直连 GitHub Releases API。
 */
object AppReleaseClient {

    const val RELEASES_URL =
        "https://api.github.com/repos/sky-initial/WHPU-campus/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/sky-initial/WHPU-campus/releases/latest"

    val MANIFEST_URLS = listOf(
        "https://fastly.jsdelivr.net/gh/sky-initial/WHPU-campus@main/release/latest.json",
        "https://cdn.jsdelivr.net/gh/sky-initial/WHPU-campus@main/release/latest.json",
        "https://gh-proxy.com/https://raw.githubusercontent.com/sky-initial/WHPU-campus/main/release/latest.json",
    )

    val DEFAULT_DOWNLOAD_MIRRORS = listOf(
        "https://gh-proxy.com/",
        "https://hk.gh-proxy.com/",
        "https://ghfast.top/",
    )

    /** 检查更新超时：单源超时控制在合理范围，确保多源回退总耗时流畅 */
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val sha256Pattern = Regex("^[0-9a-fA-F]{64}$")

    internal fun normalizeMirrors(raw: List<String>?): List<String> {
        val valid = raw.orEmpty()
            .map { it.trim() }
            .filter { it.startsWith("https://", ignoreCase = true) }
            .map { if (it.endsWith("/")) it else "$it/" }
            .distinct()
        return valid.ifEmpty { DEFAULT_DOWNLOAD_MIRRORS }
    }

    internal fun normalizeSha256(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        return if (sha256Pattern.matches(clean)) clean.uppercase() else null
    }

    /** 解析仓库 `release/latest.json` 清单 */
    internal fun parseManifest(body: String): AppRelease? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val version = root["version"]?.jsonPrimitive?.content?.trim().orEmpty()
            .removePrefix("v").removePrefix("V")
        if (version.isBlank()) return@runCatching null
        val mirrorList = root["mirrors"]?.jsonArray
            ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
        AppRelease(
            version = version,
            notes = root["notes"]?.jsonPrimitive?.content.orEmpty(),
            pageUrl = root["pageUrl"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: RELEASES_PAGE_URL,
            downloadUrl = root["downloadUrl"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
            apkName = root["apkName"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
            apkSizeBytes = root["apkSizeBytes"]?.jsonPrimitive?.longOrNull,
            apkSha256 = normalizeSha256(root["apkSha256"]?.jsonPrimitive?.content),
            mirrors = normalizeMirrors(mirrorList),
        )
    }.getOrNull()?.takeIf { it.version.isNotBlank() }

    internal fun parseRelease(body: String): AppRelease? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val version = root["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        if (version.isBlank()) return@runCatching null
        val assets = root["assets"]?.jsonArray ?: JsonArray(emptyList())
        val apk = assets.map { it.jsonObject }
            .firstOrNull { (it["name"]?.jsonPrimitive?.content ?: "").endsWith(".apk", ignoreCase = true) }
        val notes = root["body"]?.jsonPrimitive?.content.orEmpty()
        val sha256FromNotes = Regex("""\b([0-9a-fA-F]{64})\b""").find(notes)?.groupValues?.getOrNull(1)
        AppRelease(
            version = version.removePrefix("v").removePrefix("V"),
            notes = notes,
            pageUrl = root["html_url"]?.jsonPrimitive?.content ?: RELEASES_PAGE_URL,
            downloadUrl = apk?.get("browser_download_url")?.jsonPrimitive?.content,
            apkName = apk?.get("name")?.jsonPrimitive?.content,
            apkSizeBytes = apk?.get("size")?.jsonPrimitive?.longOrNull,
            apkSha256 = normalizeSha256(sha256FromNotes),
            mirrors = DEFAULT_DOWNLOAD_MIRRORS,
        )
    }.getOrNull()?.takeIf { it.version.isNotBlank() }

    private fun fetchText(url: String, accept: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("User-Agent", "WHPU-Pocket")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            response.body?.string()
        }
    }.getOrNull()

    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        for (url in MANIFEST_URLS) {
            val body = fetchText(url, "application/json") ?: continue
            val parsed = parseManifest(body)
            if (parsed != null) return@withContext parsed
        }
        val apiBody = fetchText(RELEASES_URL, "application/vnd.github+json") ?: return@withContext null
        parseRelease(apiBody)
    }
}

/**
 * 检测更新的进程内状态中心：更多页入口、弹窗、dock 角标共享同一份。
 *
 *  · 开屏静默查一次（[checkSilently]，失败无声，红点不误报也不打扰）；
 *  · 手动查（[checkExplicit]）给弹窗完整的 Checking→结论 状态；
 *  · 「不再提醒」落在 UiPrefsStore（[setUpdateMutedVersion]），重启后依然生效。
 */
object UpdateCenter {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _release = MutableStateFlow<AppRelease?>(null)
    /** 最近一次成功拉到的远端 release；null = 还没查到过（不等于没有新版） */
    val release: StateFlow<AppRelease?> = _release

    /** 手动检查的阶段性状态，弹窗用来显示「正在检查 / 已是最新 / 网络不通」 */
    sealed interface Phase {
        data object Idle : Phase
        data object Checking : Phase
        data object Done : Phase
    }

    private val _phase = MutableStateFlow<Phase>(Phase.Idle)
    val phase: StateFlow<Phase> = _phase

    /** 应用内 APK 下载状态 */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(
            val version: String,
            val downloadedBytes: Long,
            val totalBytes: Long,
            val sourceLabel: String = "",
        ) : DownloadState
        data class Ready(
            val version: String,
            val filePath: String,
            val fileSizeBytes: Long,
            val autoLaunchPending: Boolean = true,
        ) : DownloadState
        data class Error(
            val version: String,
            val message: String,
        ) : DownloadState
    }

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState: StateFlow<DownloadState> = _downloadState

    private var downloadJob: Job? = null

    /** 被「不再提醒」的版本号；持久化在 UiPrefsStore，重启后依然生效 */
    val mutedVersion: StateFlow<String?> =
        AppGraph.uiPrefsStore.flow
            .map { it.updateMutedVersion }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** 静默检查：只改 [release]，失败保持 null（红点自然不亮） */
    fun checkSilently() {
        scope.launch { _release.value = AppReleaseClient.latest() }
    }

    /** 手动检查：完整走一遍 Checking → Done，结论状态由 phase + release 表达 */
    fun checkExplicit() {
        scope.launch {
            _phase.value = Phase.Checking
            val result = AppReleaseClient.latest()
            _release.value = result
            _phase.value = Phase.Done
        }
    }

    /** 启动应用内下载安装包；同版本若正在下载则忽略重复触发 */
    fun startDownload(context: Context, release: AppRelease, preferMirror: Boolean = true) {
        val current = _downloadState.value
        if (current is DownloadState.Downloading && current.version == release.version) return
        val appContext = context.applicationContext
        downloadJob?.cancel()
        _downloadState.value = DownloadState.Downloading(
            version = release.version,
            downloadedBytes = 0L,
            totalBytes = release.apkSizeBytes ?: -1L,
            sourceLabel = if (preferMirror) "正在连接加速镜像…" else "正在直连 GitHub…",
        )
        downloadJob = scope.launch {
            try {
                val file = AppUpdateInstaller.downloadApk(
                    context = appContext,
                    release = release,
                    preferMirror = preferMirror,
                ) { done, total, sourceLabel ->
                    _downloadState.value = DownloadState.Downloading(
                        version = release.version,
                        downloadedBytes = done,
                        totalBytes = total,
                        sourceLabel = sourceLabel,
                    )
                }
                _downloadState.value = DownloadState.Ready(
                    version = release.version,
                    filePath = file.absolutePath,
                    fileSizeBytes = file.length(),
                    autoLaunchPending = true,
                )
            } catch (ce: CancellationException) {
                if (_downloadState.value is DownloadState.Downloading) {
                    _downloadState.value = DownloadState.Idle
                }
                throw ce
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() }
                    ?: "所有下载线路均暂时不可用，请稍后重试"
                _downloadState.value = DownloadState.Error(
                    version = release.version,
                    message = msg,
                )
            }
        }
    }

    fun consumeAutoLaunch() {
        val cur = _downloadState.value
        if (cur is DownloadState.Ready && cur.autoLaunchPending) {
            _downloadState.value = cur.copy(autoLaunchPending = false)
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _downloadState.value = DownloadState.Idle
    }

    fun resetDownloadError() {
        if (_downloadState.value is DownloadState.Error) {
            _downloadState.value = DownloadState.Idle
        }
    }

    suspend fun setUpdateMutedVersion(v: String?) {
        AppGraph.uiPrefsStore.setUpdateMutedVersion(v)
    }
}
