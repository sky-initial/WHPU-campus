package com.zzupocket.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.UiPrefs
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.GroupedActionRow
import com.zzupocket.app.ui.components.GroupedListCard
import com.zzupocket.app.ui.components.SectionHeader

/**
 * 统一系统设置页（从「此刻 / 校园」右上角齿轮进入），让主 Tab 彻底聚焦高频校园业务。
 */
@Composable
fun WhpuSettingsScreen(
    currentVersion: String,
    remoteVersion: String?,
    hasUpdate: Boolean,
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenClassDnd: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenUpdate: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val prefsFlow = remember { AppGraph.uiPrefsStore.flow }
    val prefs by prefsFlow.collectAsStateWithLifecycle(initialValue = UiPrefs())
    val activeStyleLabel = when (prefs.visualStyle) {
        AppVisualStyle.TACTILE -> "硬件原子"
        AppVisualStyle.FLUID -> "流体光感"
        AppVisualStyle.EDITORIAL -> "瑞士极简"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(title = "设置", onBack = onBack, centered = true) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "visual_group") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("个性化与视觉")
                    GroupedListCard {
                        GroupedActionRow(
                            icon = Icons.Rounded.Palette,
                            title = "外观与视觉风格",
                            subtitle = "三套界面风格、深浅色与动态取色",
                            badgeText = activeStyleLabel,
                            onClick = onOpenAppearance,
                            showDivider = false,
                        )
                    }
                }
            }

            item(key = "schedule_group") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("账号与实用工具")
                    GroupedListCard {
                        GroupedActionRow(
                            icon = Icons.Rounded.Sync,
                            title = "学校登录与课表同步",
                            subtitle = "统一身份认证 · 教学服务管理平台",
                            onClick = onOpenLogin,
                        )
                        GroupedActionRow(
                            icon = Icons.Rounded.DoNotDisturbOn,
                            title = "上课免打扰与实时提醒",
                            subtitle = "按真实课表与考试自动切换 · 灵动岛倒计时",
                            onClick = onOpenClassDnd,
                        )
                        GroupedActionRow(
                            icon = Icons.Rounded.IosShare,
                            title = "导出课表与日程",
                            subtitle = "支持 .ics 日历、JSON 与高清长图",
                            onClick = onOpenExport,
                            showDivider = false,
                        )
                    }
                }
            }

            item(key = "app_group") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("应用")
                    GroupedListCard {
                        GroupedActionRow(
                            icon = Icons.Rounded.SystemUpdate,
                            title = "检查更新",
                            subtitle = "当前 v$currentVersion · 支持弹窗查看更新日志",
                            badgeText = if (hasUpdate && remoteVersion != null) "v$remoteVersion" else null,
                            showDot = hasUpdate,
                            onClick = onOpenUpdate,
                        )
                        GroupedActionRow(
                            icon = Icons.Rounded.Info,
                            title = "关于 WHPU Pocket",
                            subtitle = "开源声明、隐私边界与版本信息",
                            onClick = onOpenAbout,
                            showDivider = false,
                        )
                    }
                }
            }
        }
    }
}
