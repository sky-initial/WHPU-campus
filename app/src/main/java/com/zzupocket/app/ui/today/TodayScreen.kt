package com.zzupocket.app.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.WhpuElectricityReading
import com.zzupocket.app.data.whpu.WhpuTerm
import com.zzupocket.app.data.whpu.cardDateTime
import com.zzupocket.app.ui.campus.formatted
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.nav.DOCK_CLEARANCE
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.tabular
import java.util.Locale

/**
 * 「今天」首页 —— Bento 仪表盘布局：
 * 顶部大字日期与教学周 → 今日考试（如有）→ 今日时间轴主卡 →
 * 宿舍电费 & 校园卡 2 列并排大数字卡 → 图书馆 & 考试安排快捷行。
 */
@Composable
fun TodayScreen(
    onOpenLogin: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenExams: () -> Unit,
    onOpenElectricity: () -> Unit,
    onOpenCard: () -> Unit,
    onOpenLibrary: () -> Unit = {},
    timelineVm: TodayTimelineViewModel = viewModel(),
    cardVm: TodayCardViewModel = viewModel(),
) {
    val electricityFlow = remember { AppGraph.whpuElectricityRepository.observeCurrent() }
    val electricity by electricityFlow.collectAsStateWithLifecycle(initialValue = null)
    val timeline by timelineVm.state.collectAsStateWithLifecycle()
    val card by cardVm.state.collectAsStateWithLifecycle()
    val semestersFlow = remember { AppGraph.scheduleRepository.observeSemesters() }
    val semesters by semestersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val realSchedule = remember(semesters) {
        semesters.any { it.isCurrent && WhpuTerm.fromSemesterId(it.id) != null }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        timelineVm.reload()
        cardVm.reload()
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
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 头部：大字「今天」+ 日期/周次副标题 + WHPU Pocket 胶囊
        item(key = "header") {
            TodayHeroHeader(
                dateText = timeline.dateText,
                week = timeline.week,
                realSchedule = realSchedule,
            )
        }

        // 未导入真实课表时的温和引导卡
        if (!realSchedule) {
            item(key = "demo_prompt") {
                DemoPromptCard(
                    onOpenLogin = onOpenLogin,
                    onOpenSchedule = onOpenSchedule,
                )
            }
        }

        // 今日考试（仅在有学期且需要展示时渲染）
        item(key = "today_exams") {
            TodayExamsCard(onOpenExams)
        }

        // 今日时间轴主卡
        item(key = "today_timeline") {
            TodayTimelineCard(state = timeline, onOpenSchedule = onOpenSchedule)
        }

        // 自定义日程（无则自动不占空间）
        if (timeline.customEntries.isNotEmpty()) {
            item(key = "custom_schedule") {
                TodayCustomScheduleCard(
                    entries = timeline.customEntries,
                    onOpenSchedule = onOpenSchedule,
                )
            }
        }

        // Bento 双列主指标：宿舍电费 + 校园卡
        item(key = "bento_metrics") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BentoElectricityCard(
                    reading = electricity?.selected,
                    onClick = onOpenElectricity,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                BentoCampusCard(
                    state = card,
                    onClick = onOpenCard,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }

        // Bento 双列快捷入口：图书馆 + 考试安排
        item(key = "bento_shortcuts") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QuickEntryTile(
                    icon = Icons.Rounded.LocalLibrary,
                    title = "图书馆",
                    subtitle = "借阅与座位",
                    onClick = onOpenLibrary,
                    modifier = Modifier.weight(1f),
                )
                QuickEntryTile(
                    icon = Icons.Rounded.EventNote,
                    title = "考试安排",
                    subtitle = "日程与倒计时",
                    onClick = onOpenExams,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TodayHeroHeader(
    dateText: String,
    week: Int?,
    realSchedule: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "今天",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val sub = buildString {
                if (dateText.isNotBlank()) append(dateText)
                if (week != null) {
                    if (isNotEmpty()) append(" · ")
                    append("第 $week 周")
                }
                if (isEmpty()) {
                    append(if (realSchedule) "本地缓存 · 北京时间" else "演示课表")
                }
            }
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StatusPill(
            text = if (realSchedule) "WHPU Pocket" else "演示模式",
        )
    }
}

@Composable
private fun DemoPromptCard(
    onOpenLogin: () -> Unit,
    onOpenSchedule: () -> Unit,
) {
    val dark = LocalIsDarkTheme.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (dark) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        },
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBadge(icon = Icons.Rounded.School)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "尚未导入学校课表",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "登录教务同步真实课表，之后全程支持离线查看",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onOpenLogin,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        Icons.Rounded.Login,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("登录并导入课表")
                }
                FilledTonalButton(
                    onClick = onOpenSchedule,
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("看演示课表")
                }
            }
        }
    }
}

@Composable
private fun BentoElectricityCard(
    reading: WhpuElectricityReading?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLow = remember(reading) {
        reading?.value?.number?.toDoubleOrNull()?.let { it < 15.0 } == true
    }
    GlassCard(onClick = onClick, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TintedIconBadge(
                    icon = Icons.Rounded.Bolt,
                    tint = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                Spacer(Modifier.weight(1f))
                if (isLow) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "宿舍电费",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = reading?.value?.formatted ?: "未查询",
                    style = MaterialTheme.typography.headlineMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = reading?.let {
                        it.room.label.ifBlank { "更新于 ${cardDateTime(it.fetchedAt)}" }
                    } ?: "点此选房间查询",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BentoCampusCard(
    state: TodayCardUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalIsDarkTheme.current
    val accent = if (dark) Color(0xFF4ADE80) else MaterialTheme.colorScheme.tertiary
    GlassCard(onClick = onClick, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TintedIconBadge(
                    icon = Icons.Rounded.CreditCard,
                    tint = MaterialTheme.colorScheme.primary,
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                Spacer(Modifier.weight(1f))
                if (state.balance != null) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "校园卡",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = state.balance?.let { "¥ ${String.format(Locale.US, "%.2f", it)}" } ?: "未同步",
                    style = MaterialTheme.typography.headlineMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (state.balance != null) {
                        "今日支出 ¥ ${String.format(Locale.US, "%.2f", state.todaySpend)}"
                    } else {
                        "点此登录同步余额"
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickEntryTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(onClick = onClick, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TintedIconBadge(icon = icon, size = 34.dp, iconSize = 18.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
