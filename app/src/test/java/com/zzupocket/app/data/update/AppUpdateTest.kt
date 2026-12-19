package com.zzupocket.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempFile

/**
 * 检测更新的纯逻辑回归：版本比较 + 红点判定。
 * 定义都在 AppUpdate（纯 Kotlin），这里钉的是对外承诺的行为。
 */
class AppUpdateTest {

    // ── compareVersions：语义比较，前缀 v 自动剥，短段补 0 ─────────────────

    @Test
    fun `比较_新版大于当前`() {
        assertEquals(1, AppUpdate.compareVersions("0.33.0", "0.32.5"))
        assertEquals(-1, AppUpdate.compareVersions("0.32.5", "0.33.0"))
        // 本地 versionName 没有v 前缀，tag常见的 v 前缀也能比
        assertEquals(1, AppUpdate.compareVersions("v0.33.0", "0.32.5"))
        assertEquals(1, AppUpdate.compareVersions("V0.33.0", "0.32.5"))
    }

    @Test
    fun `比较_相等与段数不齐`() {
        assertEquals(0, AppUpdate.compareVersions("0.32.5", "0.32.5"))
        // 短段补 0："0.33" 与 "0.33.0" 同义
        assertEquals(0, AppUpdate.compareVersions("0.33", "0.33.0"))
        assertEquals(0, AppUpdate.compareVersions(null, null))
        assertEquals(0, AppUpdate.compareVersions("", ""))
    }

    @Test
    fun `比较_非法段按0处理不抛异常`() {
        // tag 里偶尔会带尾巴（"0.33.0-rc1"）：数字前缀截断拿值，其余当 0
        assertEquals(1, AppUpdate.compareVersions("0.33.0-rc1", "0.32.5"))
        // 段首不是数字 → 该段 0；比大小看更前面的段
        assertEquals(1, AppUpdate.compareVersions("1.0", "0.x.1"))
    }

    @Test
    fun `比较_预发后缀_rc小于正式`() {
        // 核心场景：装了 rc1 的用户，正式 0.33.0 发布后必须能看到红点
        assertEquals(-1, AppUpdate.compareVersions("0.33.0-rc1", "0.33.0"))
        assertEquals(1, AppUpdate.compareVersions("0.33.0", "0.33.0-rc1"))
        assertEquals(0, AppUpdate.compareVersions("0.33.0-rc1", "0.33.0-rc1"))
        // rc 之间比后缀数字
        assertEquals(-1, AppUpdate.compareVersions("0.33.0-rc1", "0.33.0-rc2"))
        // 数字段有差时后缀不参与
        assertEquals(-1, AppUpdate.compareVersions("0.32.9-rc2", "0.33.0-rc1"))
    }

    // ── shouldShowDot：红点状态机 ───────────────────────────────────────

    @Test
    fun `红点_有新版才亮`() {
        assertTrue(AppUpdate.shouldShowDot("0.32.5", "0.33.0", muted = null))
        assertFalse(AppUpdate.shouldShowDot("0.33.0", "0.33.0", muted = null))
        assertFalse(AppUpdate.shouldShowDot("0.33.0", "0.32.5", muted = null))
        // 远端还没查到过（null）：红点不亮 —— 不确定的事不吓唬人
        assertFalse(AppUpdate.shouldShowDot("0.32.5", latest = null, muted = null))
    }

    @Test
    fun `红点_屏蔽只认具体版本`() {
        // 屏蔽 0.33.0 后，再拉到 0.33.0 不亮
        assertFalse(AppUpdate.shouldShowDot("0.32.5", "0.33.0", muted = "0.33.0"))
        // 但出了更新的 0.34.0，照样亮（屏蔽不等于一键关提醒）
        assertTrue(AppUpdate.shouldShowDot("0.32.5", "0.34.0", muted = "0.33.0"))
        // 屏蔽的版本比远端旧（用户从老版本直接来的）：照样亮
        val latest = "0.34.0"
        assertTrue(AppUpdate.shouldShowDot("0.32.5", latest, muted = "0.32.9"))
    }

    @Test
    fun `远端仓库指向WHPU且正确解析APK直链`() {
        assertEquals(
            "https://api.github.com/repos/sky-initial/WHPU-campus/releases/latest",
            AppReleaseClient.RELEASES_URL,
        )
        val parsed = AppReleaseClient.parseRelease(
            """{
                "tag_name": "v0.34.0",
                "body": "正式版发布",
                "html_url": "https://github.com/sky-initial/WHPU-campus/releases/tag/v0.34.0",
                "assets": [
                    {"name": "mapping.txt", "size": 1234, "browser_download_url": "https://example.test/mapping.txt"},
                    {"name": "WHPU-Pocket-0.34.0.apk", "size": 20485760, "browser_download_url": "https://example.test/WHPU-Pocket-0.34.0.apk"}
                ]
            }""",
        )!!
        assertEquals("0.34.0", parsed.version)
        assertEquals("正式版发布", parsed.notes)
        assertEquals("https://example.test/WHPU-Pocket-0.34.0.apk", parsed.downloadUrl)
        assertEquals("WHPU-Pocket-0.34.0.apk", parsed.apkName)
        assertEquals(20485760L, parsed.apkSizeBytes)
    }

    @Test
    fun `安装包校验与文件名清洗正确`() {
        assertEquals("WHPU-Pocket-0.35.0.apk", AppUpdateInstaller.safeApkFileName("v0.35.0"))
        assertEquals("WHPU-Pocket-.._.._evil.apk", AppUpdateInstaller.safeApkFileName("../../evil"))
        assertEquals("19.5 MB", AppUpdateInstaller.formatBytes(20_485_760L))
        assertEquals("512 KB", AppUpdateInstaller.formatBytes(512L * 1024L))

        val validApk: File = createTempFile(suffix = ".apk").toFile()
        val htmlPage: File = createTempFile(suffix = ".apk").toFile()
        try {
            validApk.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
            val actualHash = AppUpdateInstaller.sha256Hex(validApk)
            assertTrue(AppUpdateInstaller.isValidApkFile(validApk, expectedSizeBytes = 6L, expectedSha256 = actualHash))
            assertFalse(AppUpdateInstaller.isValidApkFile(validApk, expectedSizeBytes = 100L))
            assertFalse(AppUpdateInstaller.isValidApkFile(validApk, expectedSizeBytes = 6L, expectedSha256 = "0".repeat(64)))

            htmlPage.writeText("<html>502 Bad Gateway</html>")
            assertFalse(AppUpdateInstaller.isValidApkFile(htmlPage))
        } finally {
            validApk.delete()
            htmlPage.delete()
        }
    }

    @Test
    fun `清单解析与多镜像下载路线排序正确`() {
        val hash = "6E806B34787B634A377E3B4A5BCF327CF16ED36FADCC12472F9423FD56B2DF74"
        val manifest = AppReleaseClient.parseManifest(
            """{
                "version": "v1.0.1",
                "notes": "修复 5G 双栈超时",
                "pageUrl": "https://github.com/sky-initial/WHPU-campus/releases/tag/v1.0.1",
                "downloadUrl": "https://github.com/sky-initial/WHPU-campus/releases/download/v1.0.1/WHPU-Pocket-1.0.1.apk",
                "apkName": "WHPU-Pocket-1.0.1.apk",
                "apkSizeBytes": 6322216,
                "apkSha256": "$hash",
                "mirrors": ["https://gh-proxy.com", "http://insecure.example/", "https://hk.gh-proxy.com/"]
            }""",
        )!!
        assertEquals("1.0.1", manifest.version)
        assertEquals(hash, manifest.apkSha256)
        assertEquals(listOf("https://gh-proxy.com/", "https://hk.gh-proxy.com/"), manifest.mirrors)

        val mirrorFirst = AppUpdateInstaller.buildDownloadCandidates(manifest, preferMirror = true)
        assertEquals(
            listOf(
                "https://gh-proxy.com/https://github.com/sky-initial/WHPU-campus/releases/download/v1.0.1/WHPU-Pocket-1.0.1.apk",
                "https://hk.gh-proxy.com/https://github.com/sky-initial/WHPU-campus/releases/download/v1.0.1/WHPU-Pocket-1.0.1.apk",
                "https://github.com/sky-initial/WHPU-campus/releases/download/v1.0.1/WHPU-Pocket-1.0.1.apk",
            ),
            mirrorFirst.map { it.url },
        )

        val directFirst = AppUpdateInstaller.buildDownloadCandidates(manifest, preferMirror = false)
        assertEquals(manifest.downloadUrl, directFirst.first().url)
        assertEquals(3, directFirst.size)
    }

    @Test
    fun `检查更新源优先实时反代而非长缓存CDN`() {
        assertTrue(AppReleaseClient.REALTIME_MANIFEST_URLS.isNotEmpty())
        assertTrue(AppReleaseClient.CDN_FALLBACK_MANIFEST_URLS.isNotEmpty())
        assertTrue(
            "实时反代应排在 jsDelivr 之前",
            AppReleaseClient.MANIFEST_URLS.first().contains("raw.githubusercontent.com"),
        )
        assertTrue(
            "jsDelivr 仅作为兜底排在后面",
            AppReleaseClient.MANIFEST_URLS.last().contains("jsdelivr.net"),
        )
        val busted = AppReleaseClient.withCacheBuster("https://gh-proxy.com/https://raw.githubusercontent.com/a/b/main/release/latest.json", 12345L)
        assertEquals("https://gh-proxy.com/https://raw.githubusercontent.com/a/b/main/release/latest.json?t=12345", busted)
    }

    @Test
    fun `版本防倒退策略与更新说明清洗正确`() {
        val v102 = AppRelease("1.0.2", "旧日志", "https://example.test/102", null)
        val v103 = AppRelease("1.0.3", "新日志", "https://example.test/103", null)
        val v103Updated = AppRelease("1.0.3", "补充后的新日志", "https://example.test/103", null)

        assertEquals(v103, AppUpdate.pickPreferredRelease(v102, v103))
        assertEquals(v103, AppUpdate.pickPreferredRelease(v103, v102))
        assertEquals(v103Updated, AppUpdate.pickPreferredRelease(v103, v103Updated))
        assertEquals(v103, AppUpdate.pickPreferredRelease(v103, null))

        val formatted = AppUpdate.formatReleaseNotes(
            """
            ## WHPU Pocket v1.0.4

            ### 更新内容
            - **检查更新实时性**：优先读取实时反代清单
            - **更新日志直显**：弹窗内可直接查看完整说明

            ### 校验信息（SHA-256）
            - `WHPU-Pocket-1.0.4.apk`：`ABCDEF`
            """.trimIndent(),
        )
        assertTrue(formatted.contains("• 检查更新实时性：优先读取实时反代清单"))
        assertTrue(formatted.contains("• 更新日志直显：弹窗内可直接查看完整说明"))
        assertFalse(formatted.contains("**"))
        assertFalse(formatted.contains("SHA-256"))
    }
}
