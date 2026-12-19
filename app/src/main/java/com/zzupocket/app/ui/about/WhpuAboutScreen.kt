package com.zzupocket.app.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.GroupedListCard
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.TintedIconBadge

@Composable
fun WhpuAboutScreen(
    currentVersion: String,
    onBack: () -> Unit,
    onCheckUpdate: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(title = "关于", onBack = onBack, centered = true) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "hero") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TintedIconBadge(
                            icon = Icons.Rounded.School,
                            size = 56.dp,
                            iconSize = 28.dp,
                        )
                        Text(
                            text = "WHPU Pocket",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        StatusPill(text = "v$currentVersion")
                        Text(
                            text = "面向武汉轻工大学的非官方校园助手，直连学校官方服务，无自建中转服务器。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onCheckUpdate,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("检查更新")
                        }
                    }
                }
            }

            item(key = "capabilities") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("功能与边界")
                    GroupedListCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AboutInfoRow(
                                icon = Icons.Rounded.PrivacyTip,
                                title = "本地离线优先与直连",
                                body = "支持真实课表、成绩与 GPA、考试、校园卡及多分组人民币电费查询与离线缓存。账号登录全程由学校官方网页完成，无统计 SDK、无广告。",
                            )
                            AboutInfoRow(
                                icon = Icons.Rounded.SystemUpdate,
                                title = "镜像加速更新",
                                body = "检查更新支持多线路镜像回退与 APK SHA-256 完整性校验，沿用统一发布签名可保留本地数据覆盖升级。",
                            )
                            AboutInfoRow(
                                icon = Icons.Rounded.Gavel,
                                title = "开源致谢",
                                body = "基于 ZZUPocket 开发，保留原项目 MIT 许可证及版权声明。",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TintedIconBadge(icon = icon, size = 30.dp, iconSize = 16.dp)
            Text(text = title, style = MaterialTheme.typography.titleSmall)
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
