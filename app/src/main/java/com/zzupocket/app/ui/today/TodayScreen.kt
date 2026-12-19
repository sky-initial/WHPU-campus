package com.zzupocket.app.ui.today

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.whpu.GradeFilter
import com.zzupocket.app.data.whpu.WhpuElectricityReading
import com.zzupocket.app.data.whpu.WhpuGradeGpaCalculator
import com.zzupocket.app.data.whpu.WhpuTerm
import com.zzupocket.app.ui.campus.SettingsTriggerButton
import com.zzupocket.app.ui.campus.formatted
import com.zzupocket.app.ui.components.AmbientAtmosphereLayer
import com.zzupocket.app.ui.components.ElectricityMeterDial
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.MiniPhysicalCampusCard
import com.zzupocket.app.ui.components.SegmentedLiveProgress
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.components.bouncyClickable
import com.zzupocket.app.ui.nav.DOCK_CLEARANCE
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import java.util.Locale

/**
 * 「此刻」（Now）首页 —— 随三套视觉风格呈现截然不同的高级空间感：
 * - [AppVisualStyle.TACTILE]：顶部 WHPU 教学周状态 + 哑光黑高对比 Hero 课程模块（带机械分段进度条）+ 电费表盘 & 芯片校园卡双磁贴 + 今日时间轴；
 * - [AppVisualStyle.FLUID]：顶部呼吸极光光晕 + 悬浮透光 Hero 实时卡 + 玻璃态三项速览条 + 通透时间轴；
 * - [AppVisualStyle.EDITORIAL]：去冗余边框的杂志级排版（竖线强调正在上/下节课 + 0.5dp 细线三列数值带 + 精准对齐日程列表）。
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
    onOpenGrades: () -> Unit = {},
    onOpenSettings: () -> Unit = onOpenDiagnostics,
    hasUpdate: Boolean = false,
    timelineVm: TodayTimelineViewModel = viewModel(),
    cardVm: TodayCardViewModel = viewModel(),
) {
    val style = LocalVisualStyle.current
    val electricityFlow = remember { AppGraph.whpuElectricityRepository.observeCurrent() }
    val electricity by electricityFlow.collectAsStateWithLifecycle(initialValue = null)
    val gradesFlow = remember { AppGraph.whpuGradeRepository.observeAllCached() }
    val allGradeSnapshots by gradesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val timeline by timelineVm.state.collectAsStateWithLifecycle()
    val card by cardVm.state.collectAsStateWithLifecycle()
    val semestersFlow = remember { AppGraph.scheduleRepository.observeSemesters() }
    val semesters by semestersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val realSchedule = remember(semesters) {
        semesters.any { it.isCurrent && WhpuTerm.fromSemesterId(it.id) != null }
    }
    val gpaSummary = remember(allGradeSnapshots) {
        WhpuGradeGpaCalculator.calculate(allGradeSnapshots, GradeFilter.ALL)
    }

    // 提取此刻的焦点课程（正在上优先，否则取下一节）
    val activeCourse = remember(timeline.entries, timeline.nowMin) {
        val courses = timeline.entries.filter { it.kind == TimelineKind.COURSE }
        val ongoing = courses.firstOrNull { it.covers(timeline.nowMin) }
        val next = courses.firstOrNull { it.startMin > timeline.nowMin }
        ongoing to next
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        timelineVm.reload()
        cardVm.reload()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AmbientAtmosphereLayer()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = DOCK_CLEARANCE + 18.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "now_header") {
                NowHeader(
                    dateText = timeline.dateText,
                    week = timeline.week,
                    realSchedule = realSchedule,
                    hasUpdate = hasUpdate,
                    onOpenSettings = onOpenSettings,
                )
            }

            if (!realSchedule) {
                item(key = "demo_prompt") {
                    DemoPromptCard(onOpenLogin = onOpenLogin, onOpenSchedule = onOpenSchedule)
                }
            }

            // 今日考试提醒（今天有考试或未同步时自动出现）
            item(key = "today_exams") {
                TodayExamsCard(onOpenExams)
            }

            // 焦点此刻模块（正在上 / 下一节 / 今日课程已完成）
            item(key = "now_hero") {
                val (ongoing, next) = activeCourse
                NowHeroCard(
                    ongoing = ongoing,
                    next = next,
                    nowMin = timeline.nowMin,
                    tomorrowHint = timeline.tomorrowHint,
                    onOpenSchedule = onOpenSchedule,
                )
            }

            // 核心校园速览区（按三套风格呈现专属形态）
            item(key = "now_metrics") {
                when (style) {
                    AppVisualStyle.TACTILE -> TactileNowMetricsRow(
                        reading = electricity?.selected,
                        card = card,
                        onOpenElectricity = onOpenElectricity,
                        onOpenCard = onOpenCard,
                    )

                    AppVisualStyle.FLUID -> FluidMetricStrip(
                        reading = electricity?.selected,
                        card = card,
                        gpaText = WhpuGradeGpaCalculator.formatGpa(gpaSummary.gpa, 2),
                        onOpenElectricity = onOpenElectricity,
                        onOpenCard = onOpenCard,
                        onOpenGrades = onOpenGrades,
                    )

                    AppVisualStyle.EDITORIAL -> EditorialMetricStrip(
                        reading = electricity?.selected,
                        card = card,
                        gpaText = WhpuGradeGpaCalculator.formatGpa(gpaSummary.gpa, 2),
                        onOpenElectricity = onOpenElectricity,
                        onOpenCard = onOpenCard,
                        onOpenGrades = onOpenGrades,
                    )
                }
            }

            // 今日完整时间轴
            item(key = "today_timeline") {
                TodayTimelineCard(state = timeline, onOpenSchedule = onOpenSchedule)
            }

            if (timeline.customEntries.isNotEmpty()) {
                item(key = "custom_schedule") {
                    TodayCustomScheduleCard(
                        entries = timeline.customEntries,
                        onOpenSchedule = onOpenSchedule,
                    )
                }
            }
        }
    }
}

@Composable
private fun NowHeader(
    dateText: String,
    week: Int?,
    realSchedule: Boolean,
    hasUpdate: Boolean,
    onOpenSettings: () -> Unit,
) {
    val style = LocalVisualStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val title = when (style) {
                AppVisualStyle.TACTILE -> if (week != null) "WHPU · 第 $week 周" else "WHPU Pocket"
                AppVisualStyle.FLUID -> "此刻"
                AppVisualStyle.EDITORIAL -> dateText.substringBefore("星期").trim().ifBlank { "此刻" }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = buildString {
                if (style == AppVisualStyle.EDITORIAL) {
                    if (week != null) append("第 $week 周")
                    val weekday = dateText.substringAfter("日", "").trim()
                    if (weekday.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(weekday)
                    }
                } else {
                    if (dateText.isNotBlank()) append(dateText)
                    if (style == AppVisualStyle.FLUID && week != null) {
                        if (isNotEmpty()) append(" · ")
                        append("第 $week 周")
                    }
                }
                if (isEmpty()) append(if (realSchedule) "本地缓存 · 北京时间" else "演示模式")
            }
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (style == AppVisualStyle.FLUID && week != null) {
            StatusPill(text = "第 $week 周")
            Spacer(Modifier.width(8.dp))
        }
        SettingsTriggerButton(
            hasUpdate = hasUpdate,
            onClick = onOpenSettings,
        )
    }
}

@Composable
private fun NowHeroCard(
    ongoing: TimelineEntry?,
    next: TimelineEntry?,
    nowMin: Int,
    tomorrowHint: String?,
    onOpenSchedule: () -> Unit,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val target = ongoing ?: next
    val isLive = ongoing != null
    val statusLabel = when {
        isLive -> "正在上课"
        next != null -> "下一节"
        else -> "今日已结束"
    }
    val progress = remember(ongoing, next, nowMin) {
        when {
            ongoing != null -> {
                val span = (ongoing.endMin - ongoing.startMin).coerceAtLeast(1)
                ((nowMin - ongoing.startMin).toFloat() / span.toFloat()).coerceIn(0.04f, 1f)
            }
            next != null -> {
                val wait = (next.startMin - nowMin).coerceAtLeast(0)
                (1f - (wait / 180f)).coerceIn(0.08f, 0.92f)
            }
            else -> 1f
        }
    }
    val remainingText = remember(ongoing, next, nowMin, tomorrowHint) {
        when {
            ongoing != null -> "还有 ${TodayTimeline.duration((ongoing.endMin - nowMin).coerceAtLeast(1))}下课"
            next != null -> {
                val wait = (next.startMin - nowMin).coerceAtLeast(1)
                val gap = if (wait < 60) "$wait 分钟" else TodayTimeline.duration(wait)
                "${gap}后开始"
            }
            else -> tomorrowHint ?: "今天没有剩余课程，好好休息"
        }
    }

    when (style) {
        AppVisualStyle.TACTILE -> {
            // 哑光黑高对比雕塑焦点模块 + 橙色呼吸点 + 机械分段进度条
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (dark) TactileColors.MatteObsidianHigh else TactileColors.MatteObsidian,
                border = BorderStroke(
                    0.8.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .bouncyClickable(onClick = onOpenSchedule),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isLive) "LIVE CLASS · $statusLabel" else "NEXT CLASS · $statusLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (target != null) TactileColors.AccentOrange else TactileColors.AccentEmerald),
                        )
                    }

                    Text(
                        text = target?.title ?: "今日课程已全部结束",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (target != null) {
                        Text(
                            text = buildString {
                                append("${TodayTimeline.clock(target.startMin)}–${TodayTimeline.clock(target.endMin)}")
                                if (target.subtitle.isNotBlank()) append(" · ${target.subtitle}")
                            },
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    SegmentedLiveProgress(progress = progress, darkSurface = true)

                    Text(
                        text = remainingText,
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = if (isLive) TactileColors.AccentOrange else Color.White.copy(alpha = 0.72f),
                    )
                }
            }
        }

        AppVisualStyle.FLUID -> {
            GlassCard(
                onClick = onOpenSchedule,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.45f else 0.35f),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatusPill(text = statusLabel)
                    Text(
                        text = target?.title ?: "今日课程已结束",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (target != null) {
                        Text(
                            text = "${TodayTimeline.clock(target.startMin)}–${TodayTimeline.clock(target.endMin)}",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (target.subtitle.isNotBlank()) {
                            Text(
                                text = target.subtitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    SegmentedLiveProgress(progress = progress, darkSurface = dark)
                    Text(
                        text = remainingText,
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        AppVisualStyle.EDITORIAL -> {
            // 瑞士极简：直接排在画布上，仅用左侧纤细强调竖线与底部细进度线，零厚重盒子
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .bouncyClickable(pressedScale = 0.985f, onClick = onOpenSchedule)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = target?.title ?: "今日课程已结束",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (target != null) {
                                buildString {
                                    append("${TodayTimeline.clock(target.startMin)} — ${TodayTimeline.clock(target.endMin)}")
                                    if (target.subtitle.isNotBlank()) append(" · ${target.subtitle}")
                                }
                            } else {
                                remainingText
                            },
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SegmentedLiveProgress(progress = progress, darkSurface = false)
                if (target != null) {
                    Text(
                        text = remainingText,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TactileNowMetricsRow(
    reading: WhpuElectricityReading?,
    card: TodayCardUi,
    onOpenElectricity: () -> Unit,
    onOpenCard: () -> Unit,
) {
    val elecYuan = remember(reading) { reading?.value?.number?.toDoubleOrNull() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassCard(
            onClick = onOpenElectricity,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                ElectricityMeterDial(balanceYuan = elecYuan)
                Spacer(Modifier.height(6.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = reading?.value?.formatted ?: "未查询",
                        style = MaterialTheme.typography.titleLarge.tabular(),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "宿舍电费",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        MiniPhysicalCampusCard(
            balanceText = card.balance?.let { "¥ ${String.format(Locale.US, "%.2f", it)}" } ?: "未同步",
            subtitle = if (card.balance != null) "今日支出 ¥ ${String.format(Locale.US, "%.2f", card.todaySpend)}" else "点此同步",
            onClick = onOpenCard,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

@Composable
private fun FluidMetricStrip(
    reading: WhpuElectricityReading?,
    card: TodayCardUi,
    gpaText: String,
    onOpenElectricity: () -> Unit,
    onOpenCard: () -> Unit,
    onOpenGrades: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            MetricStripCell(
                label = "宿舍电费",
                value = reading?.value?.formatted ?: "—",
                onClick = onOpenElectricity,
                modifier = Modifier.weight(1f),
            )
            MetricStripCell(
                label = "校园卡",
                value = card.balance?.let { "¥${String.format(Locale.US, "%.1f", it)}" } ?: "—",
                onClick = onOpenCard,
                modifier = Modifier.weight(1f),
            )
            MetricStripCell(
                label = "GPA",
                value = gpaText,
                onClick = onOpenGrades,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun EditorialMetricStrip(
    reading: WhpuElectricityReading?,
    card: TodayCardUi,
    gpaText: String,
    onOpenElectricity: () -> Unit,
    onOpenCard: () -> Unit,
    onOpenGrades: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MetricStripCell(
                label = "宿舍电费",
                value = reading?.value?.formatted ?: "—",
                onClick = onOpenElectricity,
                modifier = Modifier.weight(1f),
            )
            MetricStripCell(
                label = "校园卡",
                value = card.balance?.let { "¥${String.format(Locale.US, "%.2f", it)}" } ?: "—",
                onClick = onOpenCard,
                modifier = Modifier.weight(1f),
            )
            MetricStripCell(
                label = "GPA",
                value = gpaText,
                onClick = onOpenGrades,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    }
}

@Composable
private fun MetricStripCell(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .bouncyClickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tabular(),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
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
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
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
                        text = "登录教务同步真实课表，之后全程离线可用",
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
                    Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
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
