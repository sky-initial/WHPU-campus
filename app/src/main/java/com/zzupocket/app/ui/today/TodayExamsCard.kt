package com.zzupocket.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.CurrentWhpuExams
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.format.DateTimeFormatter

data class TodayExamsUi(val cache: CurrentWhpuExams, val now: Instant)

class TodayExamsViewModel : ViewModel() {
    private val clock = flow {
        while (true) {
            emit(Instant.now())
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    val state = combine(AppGraph.whpuExamRepository.observeCurrent(), clock, ::TodayExamsUi)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), null)
}

@Composable
fun TodayExamsCard(onOpenExams: () -> Unit, vm: TodayExamsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val current = state ?: return
    TodayExamsContent(current, onOpenExams)
}

@Composable
internal fun TodayExamsContent(state: TodayExamsUi, onOpenExams: () -> Unit) {
    val term = state.cache.term ?: return
    val today = state.now.atZone(WhpuCalendar.zone).toLocalDate()
    val exams = state.cache.on(today)
    val fetchedAt = state.cache.snapshot?.fetchedAt
    // 今天没有考试且已同步时，不再用一大张空卡片占用首页黄金首屏，由底部「考试安排」快捷卡直达
    if (fetchedAt != null && exams.isEmpty() && state.cache.unplacedCount == 0) return

    val dateFormat = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(WhpuCalendar.zone) }
    val dark = LocalIsDarkTheme.current
    GlassCard(
        onClick = onOpenExams,
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (exams.isNotEmpty()) {
            if (dark) MaterialTheme.colorScheme.surfaceContainerHigh
            else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
        } else {
            if (dark) MaterialTheme.colorScheme.surfaceContainer
            else MaterialTheme.colorScheme.surfaceContainerLowest
        },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBadge(
                    icon = Icons.Rounded.EditCalendar,
                    tint = if (exams.isNotEmpty()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (fetchedAt == null) "考试安排" else if (exams.isNotEmpty()) "今日考试 · ${exams.size} 场" else "今日考试",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "${term.year}—${term.year + 1} ${if (term.code == "3") "第一" else "第二"}学期",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (exams.isNotEmpty()) {
                    StatusPill(
                        text = "请核对考场",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                } else {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (fetchedAt == null) {
                Text(
                    text = "本学期尚未同步考试，点击查询或手动添加。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                exams.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (dark) 0.45f else 0.85f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.exam.courseName,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = item.time.status(state.now),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = "${item.time.start}–${item.time.end} · 考场 ${item.exam.location ?: "未公布"}",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            item.exam.campus?.let {
                                Text(
                                    text = "校区：$it",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (state.cache.unplacedCount > 0) {
                    Text(
                        text = "${state.cache.unplacedCount} 场考试时间未公布或暂无法识别，点击查看完整列表。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    text = "更新于 ${dateFormat.format(Instant.ofEpochMilli(fetchedAt))} · 查看全部考试",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
