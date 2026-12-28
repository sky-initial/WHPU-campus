package com.zzupocket.app.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.tabular
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.core.ScheduleText
import com.zzupocket.app.data.repo.ScheduleRepository
import com.zzupocket.app.domain.FocusStats
import com.zzupocket.app.domain.Phase
import com.zzupocket.app.domain.PlanColor
import com.zzupocket.app.ui.schedule.parseCourseColorArgb
import com.zzupocket.app.domain.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 「今天」时间轴的界面状态 */
data class TodayTimelineUi(
    val loaded: Boolean = false,
    /** 当前是学期第几周（拿不到就是 null） */
    val week: Int? = null,
    val dateText: String = "",
    val entries: List<TimelineEntry> = emptyList(),
    /** 现在时刻（当天第几分钟），用来画"现在"那条线、并高亮进行中的一段 */
    val nowMin: Int = 0,
    val courseCount: Int = 0,
    /** 今天累计专注秒数（只算 FOCUS 段） */
    val focusSeconds: Int = 0,
    /** 今天完成的番茄数 */
    val focusCount: Int = 0,
    /** "下一节 14:00《…》· 40 分钟后" 这类提示 */
    val nextHint: String? = null,
    /** 今天一节课也没有时："明天 08:00《…》" —— 空态也能回答"那我下节课是啥" */
    val tomorrowHint: String? = null,
    /** 有课日子的脚注："明天 3 节 · 第一节 08:00《…》" */
    val tomorrowSummary: String? = null,
    /** 今天**自己加的**日程（课表里的自定义日程），单独列一张卡，不和教务课程混在一起 */
    val customEntries: List<TimelineEntry> = emptyList(),
)

class TodayTimelineViewModel : ViewModel() {

    private val scheduleRepo: ScheduleRepository = AppGraph.scheduleRepository

    private val _state = MutableStateFlow(TodayTimelineUi())
    val state: StateFlow<TodayTimelineUi> = _state.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    /** 从课表/专注页切回来时调用 —— 时间轴是会变的 */
    fun reload() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        scheduleRepo.ensureDemoTimetable()
        val now = System.currentTimeMillis()
        val nowMin = com.zzupocket.app.data.whpu.WhpuCalendar.now().let { it.hour * 60 + it.minute }
        val today = com.zzupocket.app.data.whpu.WhpuCalendar.today()

        // 本科 + 研究生统一口径：研究生账号没有学期行，也要能看到今天的课
        val sessions = runCatching {
            com.zzupocket.app.data.repo.TodayTimetable
                .sessionsOn(scheduleRepo, AppGraph.uiPrefsStore, today)
        }.getOrDefault(emptyList())
        val periods = scheduleRepo.currentSemester()?.let { scheduleRepo.periodsForSemester(it.id) } ?: scheduleRepo.periods()

        // 今天（按 FocusStats 的口径：凌晨 4 点起算）的专注记录
        val dayStart = FocusStats.dayStart(FocusStats.dayKey(now))
        val records = runCatching { AppGraph.focusRepository.recordsSince(dayStart) }
            .getOrDefault(emptyList())
            .filter { it.phase == Phase.FOCUS }

        // 每门课今天已经专注了多少（番茄钟计时时会把课程写进 contextRef）
        val focusByRef = records.filter { it.contextRef.isNotBlank() }
            .groupBy { it.contextRef }
            .mapValues { (_, list) -> list.sumOf { it.actualSeconds } }

        val courseEntries = sessions
            .mapNotNull { session -> courseEntry(session, periods, null, focusByRef) }
            .sortedBy { it.startMin }
        val customEntries = sessions
            .filter { it.source == ScheduleRepository.SOURCE_CUSTOM }
            .mapNotNull { session -> courseEntry(session, periods, null, focusByRef) }
            .sortedBy { it.startMin }
        val focusEntries = records
            .map { record -> focusEntry(record) }
            .filter { it.endMin > it.startMin }
            .sortedBy { it.startMin }

        // 明天的课概览：没课的空态给"明天第一节"，有课的日子给"明天 N 节"脚注
        val tomorrowEntries = runCatching {
            com.zzupocket.app.data.repo.TodayTimetable
                .sessionsOn(scheduleRepo, AppGraph.uiPrefsStore, today.plusDays(1))
                .mapNotNull { courseEntry(it, periods, null, emptyMap()) }
                .sortedBy { it.startMin }
        }.getOrDefault(emptyList())
        val tomorrowHint = if (courseEntries.isEmpty()) {
            tomorrowEntries.firstOrNull()
                ?.let { "明天 ${TodayTimeline.clock(it.startMin)}《${it.title}》" }
        } else {
            null
        }
        val tomorrowSummary = if (courseEntries.isNotEmpty()) {
            tomorrowEntries.takeIf { it.isNotEmpty() }?.let { list ->
                "明天 ${list.size} 节 · 第一节 ${TodayTimeline.clock(list.first().startMin)}《${list.first().title}》"
            }
        } else {
            null
        }

        _state.value = TodayTimelineUi(
            loaded = true,
            week = com.zzupocket.app.data.repo.TodayTimetable.currentWeekAt(scheduleRepo, AppGraph.uiPrefsStore, today),
            dateText = DATE_FMT.format(today),
            // 只画**真实发生的事**：课 / 自己加的日程 / 已完成的专注。
            //
            // 课与课之间的"空档"不再画（用户明确说「空档 30 分钟 / 可以塞一个专注」这类
            // 提示是噪音，今天页只该显示课和日程）。空档本身仍在 TodayTimeline.build 里算、
            // 也仍有单测 —— 以后要做"课间可用时间"直接取用即可，这里只是不渲染。
            entries = TodayTimeline.build(courseEntries, focusEntries)
                .filter { it.kind != TimelineKind.GAP },
            nowMin = nowMin,
            courseCount = sessions.size,
            focusSeconds = records.sumOf { it.actualSeconds },
            focusCount = records.count { it.completed },
            nextHint = nextHint(courseEntries, nowMin),
            tomorrowHint = tomorrowHint,
            tomorrowSummary = tomorrowSummary,
            customEntries = customEntries,
        )
    }

    private fun courseEntry(
        session: Session,
        periods: List<com.zzupocket.app.domain.Period>,
        semesterId: Int?,
        focusByRef: Map<String, Int>,
    ): TimelineEntry? {
        val startPeriod = periods.firstOrNull { it.indexNo == session.startUnit }
        val endPeriod = periods.firstOrNull { it.indexNo == session.endUnit }
        val start = TodayTimeline.minuteOfDay(startPeriod?.startText ?: session.startTime) ?: return null
        val end = TodayTimeline.minuteOfDay(endPeriod?.endText ?: session.endTime) ?: (start + 45)
        val ref = semesterId?.let {
            "course:${ScheduleRepository.courseKeyOf(it, session.courseCode)}"
        }
        return TimelineEntry(
            kind = TimelineKind.COURSE,
            startMin = start,
            endMin = end,
            title = session.courseName,
            // 老师不进时间轴（点开课程详情能看到）；地点统一规整成"南2 206"
            subtitle = ScheduleText.tidyPlace(session.roomText ?: session.campusText).orEmpty(),
            colorArgb = parseCourseColorArgb(session.color) ?: PlanColor.of(session.color)?.argb,
            focusSeconds = ref?.let { focusByRef[it] } ?: 0,
        )
    }

    private fun focusEntry(record: com.zzupocket.app.domain.FocusRecord): TimelineEntry {
        val start = TodayTimeline.minuteOfEpoch(record.startedAt)
        val rawEnd = TodayTimeline.minuteOfEpoch(maxOf(record.endedAt, record.startedAt))
        // 跨零点（凌晨那一段）时把终点夹到当天末尾，避免出现负数长度
        val end = if (rawEnd <= start) minOf(1440, start + (record.actualSeconds / 60).coerceAtLeast(1)) else rawEnd
        return TimelineEntry(
            kind = TimelineKind.FOCUS,
            startMin = start,
            endMin = end,
            title = record.tagName.ifBlank { "专注" },
            subtitle = FocusStats.humanDuration(record.actualSeconds) +
                if (record.completed) "" else " · 中断",
        )
    }

    /** "正在上《…》· 还有 32 分钟下课" / "下一节 14:00《…》· 40 分钟后" */
    private fun nextHint(courses: List<TimelineEntry>, nowMin: Int): String? {
        courses.firstOrNull { it.covers(nowMin) }?.let { ongoing ->
            return "正在上《${ongoing.title}》· 还有 " +
                "${TodayTimeline.duration(ongoing.endMin - nowMin)}下课"
        }
        val next = courses.filter { it.startMin > nowMin }.minByOrNull { it.startMin }
        if (next != null) {
            val wait = next.startMin - nowMin
            val gapText = if (wait < 60) "$wait 分钟" else TodayTimeline.duration(wait)
            // 以前这里还会补一句「够一个番茄」——属于替用户做决定的多余提示，去掉
            return "下一节 ${TodayTimeline.clock(next.startMin)}《${next.title}》· ${gapText}后"
        }
        return if (courses.isEmpty()) null else "今天的课已上完"
    }

    private companion object {
        val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("M 月 d 日 EEEE", Locale.CHINA)
    }
}

/**
 * 「今天」页的时间轴卡片：把**上课 / 已完成的专注**画在同一根轴上。点一下跳到课表。
 *
 * 刻意不画"课间空档"那一行（见 `load()` 里的说明）：今天页只该回答
 * "我今天有什么课、已经专注了什么"，不替用户安排空档怎么用。
 */
@Composable
fun TodayTimelineCard(
    state: TodayTimelineUi,
    onOpenSchedule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalIsDarkTheme.current
    GlassCard(
        onClick = onOpenSchedule,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBadge(
                    icon = Icons.Rounded.CalendarMonth,
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "今日课表与专注",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (state.courseCount > 0 || state.focusSeconds > 0) {
                        val meta = buildString {
                            if (state.courseCount > 0) append("${state.courseCount} 节安排")
                            if (state.focusSeconds > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("专注 ${FocusStats.humanDuration(state.focusSeconds)}")
                            }
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(20.dp),
                )
            }

            state.nextHint?.let { hint ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (dark) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = if (dark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!state.loaded) {
                Text(
                    text = "读取中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (state.entries.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "今天没有课，也没有专注记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.tomorrowHint?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            } else {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                )
                TimelineList(state)
                state.tomorrowSummary?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineList(state: TodayTimelineUi) {
    val entries = state.entries
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        var nowPlaced = false
        entries.forEach { entry ->
            if (!nowPlaced && entry.startMin > state.nowMin) {
                NowRow(state.nowMin)
                nowPlaced = true
            }
            TimelineRow(entry = entry, nowMin = state.nowMin)
        }
        if (!nowPlaced) NowRow(state.nowMin)
    }
}

/** 「现在 HH:mm」那条线 */
@Composable
private fun NowRow(nowMin: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = TodayTimeline.clock(nowMin),
            style = MaterialTheme.typography.labelMedium.tabular(),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.width(48.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.width(16.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error),
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "现在",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun TimelineRow(entry: TimelineEntry, nowMin: Int) {
    val ongoing = entry.covers(nowMin)
    val railColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val dotColor = when (entry.kind) {
        TimelineKind.COURSE -> entry.colorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
        TimelineKind.FOCUS -> MaterialTheme.colorScheme.tertiary
        TimelineKind.GAP -> MaterialTheme.colorScheme.surfaceVariant
    }
    val titleColor = when {
        ongoing -> MaterialTheme.colorScheme.primary
        entry.kind == TimelineKind.GAP -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(
            modifier = Modifier.width(48.dp).padding(top = 2.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = TodayTimeline.clock(entry.startMin),
                style = MaterialTheme.typography.labelMedium.tabular(),
                fontWeight = if (ongoing) FontWeight.SemiBold else FontWeight.Medium,
                color = if (ongoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = TodayTimeline.clock(entry.endMin),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.width(16.dp).fillMaxHeight()) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .width(1.5.dp)
                    .fillMaxHeight()
                    .background(railColor),
            )
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 6.dp)
                    .size(if (ongoing) 10.dp else 7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f).padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entryTitle(entry),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (entry.kind == TimelineKind.GAP) FontWeight.Normal else FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (ongoing) {
                    Spacer(Modifier.width(8.dp))
                    StatusPill(text = "进行中")
                }
            }
            entrySubtitle(entry)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.kind == TimelineKind.COURSE && entry.focusSeconds > 0) {
                Text(
                    text = "已专注 ${FocusStats.humanDuration(entry.focusSeconds)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

private fun entryTitle(entry: TimelineEntry): String = entry.title

private fun entrySubtitle(entry: TimelineEntry): String? =
    entry.subtitle.takeIf { it.isNotBlank() }
