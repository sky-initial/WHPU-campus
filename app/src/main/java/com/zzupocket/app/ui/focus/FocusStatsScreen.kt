package com.zzupocket.app.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.domain.FocusHeatmap
import com.zzupocket.app.domain.FocusStats
import com.zzupocket.app.domain.FocusSummary
import com.zzupocket.app.domain.FocusTotals
import com.zzupocket.app.domain.TagTotal
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun FocusStatsScreen(
    onBack: () -> Unit,
    vm: FocusStatsViewModel = viewModel(),
) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { FocusStats.dayKey(System.currentTimeMillis()) }
    val summary = remember(records, today) {
        FocusStats.summarize(records, System.currentTimeMillis())
    }
    val secondsByDay = remember(records) { FocusStats.secondsByDay(records) }
    val streak = remember(secondsByDay, today) { FocusHeatmap.streak(secondsByDay, today) }

    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(title = "学习统计", onBack = onBack, centered = true) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "overview") {
                OverviewCard(summary, streak)
            }

            item(key = "heatmap") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("打卡热力图")
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FocusHeatmap(
                                secondsByDay = secondsByDay,
                                today = today,
                                selectedDay = selectedDay,
                                onDayClick = { day ->
                                    selectedDay = if (selectedDay == day) null else day
                                },
                                modifier = Modifier.padding(start = 12.dp),
                            )
                            SelectedDayLine(selectedDay, secondsByDay)
                            HeatmapLegend(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }

            item(key = "periods") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("周期汇总")
                    PeriodCard(summary)
                }
            }

            item(key = "tags") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("标签分布")
                    TagCard(summary.perTag)
                }
            }
        }
    }
}

@Composable
private fun OverviewCard(summary: FocusSummary, streak: Int) {
    val style = LocalVisualStyle.current
    val highlightColor = if (style == AppVisualStyle.TACTILE) TactileColors.AccentOrange else MaterialTheme.colorScheme.primary
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BigStat(
                    label = "累计专注",
                    value = FocusStats.humanDuration(summary.allTime.seconds),
                    highlight = true,
                    highlightColor = highlightColor,
                    modifier = Modifier.weight(1f),
                )
                BigStat(
                    label = "累计番茄",
                    value = "${summary.allTime.sessions} 个",
                    modifier = Modifier.weight(1f),
                )
                BigStat(
                    label = "连续打卡",
                    value = if (streak > 0) "$streak 天" else "—",
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "按凌晨 4 点切分自然日：深夜学习归入当天统计。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BigStat(
    label: String,
    value: String,
    highlight: Boolean = false,
    highlightColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.tabular(),
            fontWeight = FontWeight.Bold,
            color = if (highlight) highlightColor else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SelectedDayLine(day: LocalDate?, secondsByDay: Map<LocalDate, Int>) {
    val text = if (day == null) {
        "点一下格子查看当天专注时长"
    } else {
        val weekday = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
        val fmt = DateTimeFormatter.ofPattern("M月d日")
        val seconds = secondsByDay[day] ?: 0
        "${day.format(fmt)} $weekday · ${FocusStats.humanDuration(seconds)}"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.tabular(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun PeriodCard(summary: FocusSummary) {
    val rows = listOf(
        "今天" to summary.today,
        "本周" to summary.week,
        "本月" to summary.month,
        "本年" to summary.year,
        "累计" to summary.allTime,
    )
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            rows.forEachIndexed { idx, (label, totals) ->
                PeriodRow(label, totals)
                if (idx < rows.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodRow(label: String, totals: FocusTotals) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(52.dp))
        Text(
            text = FocusStats.humanDuration(totals.seconds),
            style = MaterialTheme.typography.titleSmall.tabular(),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${totals.sessions} 个番茄",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TagCard(perTag: List<TagTotal>) {
    val style = LocalVisualStyle.current
    val barColor = if (style == AppVisualStyle.TACTILE) TactileColors.AccentOrange else MaterialTheme.colorScheme.primary
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (perTag.isEmpty()) {
                Text(
                    text = "还没有专注记录，去专注页拖动表盘开一个番茄试试。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            val max = perTag.maxOf { it.totals.seconds }.coerceAtLeast(1)
            perTag.forEach { tag ->
                TagRow(tag, max, barColor)
            }
        }
    }
}

@Composable
private fun TagRow(tag: TagTotal, maxSeconds: Int, barColor: androidx.compose.ui.graphics.Color) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tag.tagName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${FocusStats.humanDuration(tag.totals.seconds)} · ${tag.totals.sessions} 个",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val fraction = (tag.totals.seconds.toFloat() / maxSeconds.toFloat()).coerceIn(0.04f, 1f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(barColor),
            )
        }
    }
}
