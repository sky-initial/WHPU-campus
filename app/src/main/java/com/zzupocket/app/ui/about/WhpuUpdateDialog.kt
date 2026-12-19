package com.zzupocket.app.ui.about

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.zzupocket.app.data.update.AppReleaseClient
import com.zzupocket.app.data.update.AppUpdate
import com.zzupocket.app.data.update.AppUpdateInstaller
import com.zzupocket.app.data.update.UpdateCenter
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun WhpuUpdateDialog(
    currentVersion: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val release by UpdateCenter.release.collectAsState(initial = null)
    val phase by UpdateCenter.phase.collectAsState(initial = UpdateCenter.Phase.Idle)
    val lastCheckFailed by UpdateCenter.lastCheckFailed.collectAsState(initial = false)
    val downloadState by UpdateCenter.downloadState.collectAsState(initial = UpdateCenter.DownloadState.Idle)
    val hasNew = AppUpdate.shouldShowDot(currentVersion, release?.version, muted = null)

    var waitingInstallPermission by remember { mutableStateOf(false) }
    var installHint by remember { mutableStateOf<String?>(null) }

    val matchingDownload = remember(downloadState, release?.version) {
        val ver = release?.version
        when (val st = downloadState) {
            is UpdateCenter.DownloadState.Downloading -> if (ver == null || st.version == ver) st else null
            is UpdateCenter.DownloadState.Ready -> if (ver == null || st.version == ver) st else null
            is UpdateCenter.DownloadState.Error -> if (ver == null || st.version == ver) st else null
            UpdateCenter.DownloadState.Idle -> null
        }
    }
    val isDownloading = matchingDownload is UpdateCenter.DownloadState.Downloading
    val isChecking = phase == UpdateCenter.Phase.Checking

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "没有找到可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    fun triggerInstall(filePath: String) {
        when (AppUpdateInstaller.launchInstaller(context, File(filePath))) {
            AppUpdateInstaller.InstallLaunchResult.LAUNCHED -> {
                waitingInstallPermission = false
                installHint = null
            }

            AppUpdateInstaller.InstallLaunchResult.NEEDS_PERMISSION -> {
                waitingInstallPermission = true
                installHint = "请在系统设置中允许「安装未知应用」，返回后会自动继续安装。"
            }

            AppUpdateInstaller.InstallLaunchResult.FAILED -> {
                waitingInstallPermission = false
                installHint = "无法拉起系统安装器，请重试下载或前往发布页手动安装。"
            }
        }
    }

    // 打开检查更新弹窗时，若当前未在下载则自动刷新一次最新清单（避免停留在旧的开屏静默缓存）
    LaunchedEffect(Unit) {
        if (!isDownloading && phase != UpdateCenter.Phase.Checking) {
            UpdateCenter.checkExplicit()
        }
    }

    LaunchedEffect(matchingDownload) {
        val ready = matchingDownload as? UpdateCenter.DownloadState.Ready
        if (ready != null && ready.autoLaunchPending) {
            UpdateCenter.consumeAutoLaunch()
            triggerInstall(ready.filePath)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val ready = matchingDownload as? UpdateCenter.DownloadState.Ready
        if (waitingInstallPermission && ready != null && AppUpdateInstaller.canInstallPackages(context)) {
            triggerInstall(ready.filePath)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = when {
                        isDownloading -> "正在下载更新"
                        hasNew -> "发现新版本"
                        isChecking && release == null -> "正在检查更新"
                        else -> "检查更新"
                    },
                    modifier = Modifier.weight(1f),
                )
                if (isChecking && release != null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    hasNew && release != null -> {
                        val r = release!!
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusPill(text = "v$currentVersion → v${r.version}")
                            r.apkSizeBytes?.takeIf { it > 0L }?.let { size ->
                                Text(
                                    text = AppUpdateInstaller.formatBytes(size),
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (r.apkSha256 != null) {
                            Text(
                                text = "支持国内镜像加速与 SHA-256 校验",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        ReleaseNotesBox(
                            version = r.version,
                            notes = r.notes,
                        )

                        when (val st = matchingDownload) {
                            is UpdateCenter.DownloadState.Downloading -> {
                                Spacer(Modifier.height(2.dp))
                                val routePrefix = st.sourceLabel.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
                                if (st.totalBytes > 0L) {
                                    val progress = (st.downloadedBytes.toFloat() / st.totalBytes.toFloat())
                                        .coerceIn(0f, 1f)
                                    val pct = (progress * 100f).toInt()
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text(
                                        text = "${routePrefix}已下载 ${AppUpdateInstaller.formatBytes(st.downloadedBytes)} / " +
                                            "${AppUpdateInstaller.formatBytes(st.totalBytes)}（$pct%）",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text(
                                        text = "${routePrefix}已下载 ${AppUpdateInstaller.formatBytes(st.downloadedBytes)}…",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            is UpdateCenter.DownloadState.Ready -> {
                                Text(
                                    text = installHint ?: "安装包已下载完成（${AppUpdateInstaller.formatBytes(st.fileSizeBytes)}），可立即安装。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            is UpdateCenter.DownloadState.Error -> {
                                Text(
                                    text = st.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = "如多次下载失败，可点击「发布页」通过浏览器获取安装包。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            null, UpdateCenter.DownloadState.Idle -> Unit
                        }
                    }

                    isChecking && release == null -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("正在查询最新版本与更新内容…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    release != null -> {
                        val r = release!!
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "当前已是最新版本",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            StatusPill(text = "v$currentVersion")
                        }
                        if (lastCheckFailed) {
                            Text(
                                text = "本次刷新未能连接网络，下方为上次获取的版本信息。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (AppUpdate.compareVersions(currentVersion, r.version) > 0) {
                            Text(
                                text = "远端最新正式版为 v${r.version}（当前本机版本更新）。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ReleaseNotesBox(
                            version = r.version,
                            notes = r.notes,
                        )
                        TextButton(onClick = { openUrl(r.pageUrl) }) {
                            Text("前往 GitHub 查看历史版本")
                        }
                    }

                    else -> {
                        Text(
                            text = if (phase == UpdateCenter.Phase.Done) {
                                "无法连接到更新服务（网络波动或连接超时），请稍后重试，或点击下方打开发布页。"
                            } else {
                                "点击「重新检查」查询最新版本与更新内容。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { openUrl(AppReleaseClient.RELEASES_PAGE_URL) }) {
                            Text("在浏览器打开发布页")
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            if (hasNew && release != null) {
                val r = release!!
                when (val st = matchingDownload) {
                    is UpdateCenter.DownloadState.Downloading -> {
                        TextButton(onClick = { UpdateCenter.cancelDownload() }) { Text("取消下载") }
                    }

                    is UpdateCenter.DownloadState.Ready -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { openUrl(r.pageUrl) }) { Text("发布页") }
                            Button(onClick = { triggerInstall(st.filePath) }) { Text("立即安装") }
                        }
                    }

                    is UpdateCenter.DownloadState.Error -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { openUrl(r.pageUrl) }) { Text("发布页") }
                            Button(onClick = {
                                installHint = null
                                UpdateCenter.startDownload(context, r, preferMirror = true)
                            }) { Text("重试下载") }
                        }
                    }

                    null, UpdateCenter.DownloadState.Idle -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (r.downloadUrl != null) {
                                TextButton(onClick = {
                                    installHint = null
                                    UpdateCenter.startDownload(context, r, preferMirror = false)
                                }) { Text("直连下载") }
                                Button(onClick = {
                                    installHint = null
                                    UpdateCenter.startDownload(context, r, preferMirror = true)
                                }) { Text("加速更新") }
                            } else {
                                Button(onClick = { openUrl(r.pageUrl) }) { Text("前往下载") }
                            }
                        }
                    }
                }
            } else {
                Button(
                    onClick = { UpdateCenter.checkExplicit() },
                    enabled = !isChecking,
                ) {
                    Text(if (isChecking) "检查中…" else "重新检查")
                }
            }
        },
        dismissButton = {
            if (hasNew && release != null && !isDownloading) {
                val targetVersion = release!!.version
                Row {
                    TextButton(onClick = {
                        scope.launch { UpdateCenter.setUpdateMutedVersion(targetVersion) }
                        onDismiss()
                    }) { Text("忽略此版本") }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
            } else {
                TextButton(onClick = onDismiss) { Text(if (isDownloading) "后台下载" else "关闭") }
            }
        },
    )
}

@Composable
private fun ReleaseNotesBox(
    version: String,
    notes: String,
) {
    val dark = LocalIsDarkTheme.current
    val formatted = remember(notes) {
        AppUpdate.formatReleaseNotes(notes).ifBlank { "（本次发布未附带更新说明）" }
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (dark) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            0.6.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.5f else 0.6f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "v$version 更新内容",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = formatted,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
