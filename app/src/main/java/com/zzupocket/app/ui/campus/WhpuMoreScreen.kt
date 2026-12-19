package com.zzupocket.app.ui.campus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.WhpuTerm
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.GroupedActionRow
import com.zzupocket.app.ui.components.GroupedListCard
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.nav.DOCK_CLEARANCE

/**
 * 「更多」校园服务台 —— 替代原内联文本按钮列表，采用清晰分组卡片与柔和徽章图标。
 */
@Composable
fun WhpuMoreScreen(
    currentVersion: String,
    remoteVersion: String?,
    hasUpdate: Boolean,
    onOpenLogin: () -> Unit,
    onOpenGrades: () -> Unit,
    onOpenExams: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenClassDnd: () -> Unit,
    onOpenCard: () -> Unit,
    onOpenElectricity: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenUpdate: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val semestersFlow = remember { AppGraph.scheduleRepository.observeSemesters() }
    val semesters by semestersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val realSchedule = remember(semesters) {
        semesters.any { it.isCurrent && WhpuTerm.fromSemesterId(it.id) != null }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = DOCK_CLEARANCE + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "more_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "更多",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onOpenAppearance) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "外观设置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "school_banner") {
            GlassCard(
                onClick = onOpenLogin,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TintedIconBadge(
                        icon = Icons.Rounded.School,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "武汉轻工大学",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (realSchedule) "已同步学校课表 · 本地离线可用" else "当前演示模式 · 点此登录导入课表",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        item(key = "academic_group") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader("教务与学习")
                GroupedListCard {
                    GroupedActionRow(
                        icon = Icons.Rounded.Sync,
                        title = "学校登录与课表同步",
                        subtitle = "统一身份认证 · 教学服务管理平台",
                        onClick = onOpenLogin,
                    )
                    GroupedActionRow(
                        icon = Icons.Rounded.Assessment,
                        title = "成绩查询",
                        subtitle = "平均学分绩点 GPA 与多格式总汇导出",
                        onClick = onOpenGrades,
                    )
                    GroupedActionRow(
                        icon = Icons.AutoMirrored.Rounded.EventNote,
                        title = "考试安排",
                        subtitle = "同步教务考试与手动添加考试日程",
                        onClick = onOpenExams,
                    )
                    GroupedActionRow(
                        icon = Icons.Rounded.IosShare,
                        title = "导出课表与日程",
                        subtitle = "支持 .ics 日历、JSON 与高清长图",
                        onClick = onOpenExport,
                    )
                    GroupedActionRow(
                        icon = Icons.Rounded.DoNotDisturbOn,
                        title = "上课免打扰与提醒",
                        subtitle = "按真实课表与考试自动切换 · 实时倒计时",
                        onClick = onOpenClassDnd,
                        showDivider = false,
                    )
                }
            }
        }

        item(key = "life_group") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader("校园生活")
                GroupedListCard {
                    GroupedActionRow(
                        icon = Icons.Rounded.CreditCard,
                        title = "校园卡",
                        subtitle = "余额查询、完整流水与微信充值入口",
                        onClick = onOpenCard,
                    )
                    GroupedActionRow(
                        icon = Icons.Rounded.Bolt,
                        title = "宿舍电费",
                        subtitle = "多分组人民币余额查询与离线缓存",
                        onClick = onOpenElectricity,
                    )
                    GroupedActionRow(
                        icon = Icons.Rounded.LocalLibrary,
                        title = "图书馆",
                        subtitle = "图书借阅与超星座位预约",
                        onClick = onOpenLibrary,
                        showDivider = false,
                    )
                }
            }
        }

        item(key = "system_group") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader("个性与系统")
                GroupedListCard {
                    GroupedActionRow(
                        icon = Icons.Rounded.Palette,
                        title = "外观设置",
                        subtitle = "动态取色、深浅色与预设主题",
                        onClick = onOpenAppearance,
                    )
                    GroupedActionRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = "检查更新",
                        subtitle = "当前 v$currentVersion",
                        badgeText = if (hasUpdate && remoteVersion != null) "v$remoteVersion" else null,
                        showDot = hasUpdate,
                        onClick = onOpenUpdate,
                    )
                    GroupedActionRow(
                        icon = Icons.Rounded.Info,
                        title = "关于",
                        subtitle = "开源声明、隐私边界与版本信息",
                        onClick = onOpenAbout,
                        showDivider = false,
                    )
                }
            }
        }
    }
}
