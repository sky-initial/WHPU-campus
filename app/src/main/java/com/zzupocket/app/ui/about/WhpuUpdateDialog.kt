package com.zzupocket.app.ui.about

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zzupocket.app.data.update.AppReleaseClient
import com.zzupocket.app.data.update.AppUpdate
import com.zzupocket.app.data.update.UpdateCenter
import kotlinx.coroutines.launch

@Composable
fun WhpuUpdateDialog(
    currentVersion: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val release by UpdateCenter.release.collectAsState(initial = null)
    val phase by UpdateCenter.phase.collectAsState(initial = UpdateCenter.Phase.Idle)
    val hasNew = AppUpdate.shouldShowDot(currentVersion, release?.version, muted = null)

    LaunchedEffect(Unit) {
        if (phase == UpdateCenter.Phase.Idle && release == null) {
            UpdateCenter.checkExplicit()
        }
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "没有找到可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    hasNew -> "发现新版本"
                    phase == UpdateCenter.Phase.Checking -> "正在检查更新"
                    else -> "检查更新"
                },
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    hasNew && release != null -> {
                        val r = release!!
                        Text(
                            text = "当前 v$currentVersion → 最新 v${r.version}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = r.notes.takeIf { it.isNotBlank() } ?: "（本次发布未附带更新说明）",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "若校园网无法直连 GitHub，可切换移动数据或点“打开发布页”下载。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    phase == UpdateCenter.Phase.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("正在向 GitHub Releases 查询最新版本…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    release != null -> {
                        val r = release!!
                        Text("当前已是最新版本：v$currentVersion", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "GitHub 最新正式版：v${r.version}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { openUrl(r.pageUrl) }) { Text("前往 GitHub 发布页") }
                    }

                    else -> {
                        Text(
                            text = if (phase == UpdateCenter.Phase.Done) {
                                "暂时无法连接 GitHub（校园网可能受限），可切换移动数据后重试。"
                            } else {
                                "点击「检查更新」向 GitHub Releases 查询最新版本。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { openUrl(AppReleaseClient.RELEASES_PAGE_URL) }) {
                            Text("在浏览器打开发布页")
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            if (hasNew && release != null) {
                val r = release!!
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (r.downloadUrl != null) {
                        TextButton(onClick = { openUrl(r.pageUrl) }) { Text("发布页") }
                    }
                    Button(onClick = { openUrl(r.downloadUrl ?: r.pageUrl) }) {
                        Text(if (r.downloadUrl != null) "下载安装包" else "前往下载")
                    }
                }
            } else {
                Button(
                    onClick = { UpdateCenter.checkExplicit() },
                    enabled = phase != UpdateCenter.Phase.Checking,
                ) {
                    Text(if (phase == UpdateCenter.Phase.Checking) "检查中…" else "重新检查")
                }
            }
        },
        dismissButton = {
            if (hasNew && release != null) {
                val targetVersion = release!!.version
                Row {
                    TextButton(onClick = {
                        scope.launch { UpdateCenter.setUpdateMutedVersion(targetVersion) }
                        onDismiss()
                    }) { Text("忽略此版") }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
            } else {
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}
