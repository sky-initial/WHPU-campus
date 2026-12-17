package com.zzupocket.app.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zzupocket.app.data.whpu.CourseReschedule
import com.zzupocket.app.data.whpu.CourseRescheduleEngine
import com.zzupocket.app.data.whpu.WholeDayRescheduleMode
import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseRescheduleDialog(
    session: Session,
    existingReschedule: CourseReschedule?,
    allSessions: List<Session>,
    availableWeeks: List<Int>,
    periods: List<Period>,
    onDismiss: () -> Unit,
    onSave: (
        cancelled: Boolean,
        newWeekIndex: Int,
        newWeekday: Int,
        newStartUnit: Int,
        newEndUnit: Int,
        newRoom: String?,
        note: String?,
    ) -> Unit,
    onRevert: ((String) -> Unit)? = null,
) {
    val minWeek = availableWeeks.minOrNull() ?: 1
    val maxWeek = maxOf(availableWeeks.maxOrNull() ?: 20, session.weekIndex)
    val maxUnit = maxOf(periods.maxOfOrNull { it.indexNo } ?: 10, session.endUnit, 10)
    val origSpan = (session.endUnit - session.startUnit).coerceAtLeast(0)

    var cancelled by remember(session.id) { mutableStateOf(existingReschedule?.cancelled ?: false) }
    var targetWeek by remember(session.id) { mutableIntStateOf(session.weekIndex.coerceIn(minWeek, maxWeek)) }
    var targetWeekday by remember(session.id) { mutableIntStateOf(session.weekday.coerceIn(1, 7)) }
    var startUnit by remember(session.id) { mutableIntStateOf(session.startUnit.coerceIn(1, maxUnit)) }
    var endUnit by remember(session.id) { mutableIntStateOf(session.endUnit.coerceIn(startUnit, maxUnit)) }
    var newRoom by remember(session.id) { mutableStateOf(existingReschedule?.newRoom.orEmpty()) }
    var note by remember(session.id) { mutableStateOf(existingReschedule?.note.orEmpty()) }

    val periodMap = remember(periods) { periods.associateBy { it.indexNo } }
    val conflicts = remember(allSessions, session.id, cancelled, targetWeek, targetWeekday, startUnit, endUnit) {
        if (cancelled) {
            emptyList()
        } else {
            CourseRescheduleEngine.findConflicts(
                activeSessions = allSessions,
                excludeSessionId = session.id,
                weekIndex = targetWeek,
                weekday = targetWeekday,
                startUnit = startUnit,
                endUnit = endUnit,
            )
        }
    }

    val origSummary = remember(session, existingReschedule) {
        val w = existingReschedule?.origWeekIndex ?: session.weekIndex
        val d = existingReschedule?.origWeekday ?: session.weekday
        val su = existingReschedule?.origStartUnit ?: session.startUnit
        val eu = existingReschedule?.origEndUnit ?: session.endUnit
        val rm = existingReschedule?.origRoom ?: session.roomText
        buildString {
            append("原安排：第${w}周 周${CourseRescheduleEngine.weekdayZh(d)} ${formatUnits(su, eu)}")
            if (!rm.isNullOrBlank()) append(" · $rm")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("单节调课 / 停课", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = session.courseName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = origSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !cancelled,
                        onClick = { cancelled = false },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("调换时间/教室") }
                    SegmentedButton(
                        selected = cancelled,
                        onClick = { cancelled = true },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("本节停课") }
                }

                if (!cancelled) {
                    StepperRow(
                        label = "目标教学周",
                        valueText = "第 $targetWeek 周",
                        canDec = targetWeek > minWeek,
                        canInc = targetWeek < maxWeek,
                        onDec = { targetWeek = (targetWeek - 1).coerceAtLeast(minWeek) },
                        onInc = { targetWeek = (targetWeek + 1).coerceAtMost(maxWeek) },
                    )

                    Text("目标星期", style = MaterialTheme.typography.labelMedium)
                    WeekdayChipRow(selected = targetWeekday, onSelect = { targetWeekday = it })

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactStepper(
                            label = "开始节",
                            valueText = "第$startUnit 节",
                            canDec = startUnit > 1,
                            canInc = startUnit < maxUnit,
                            onDec = {
                                val next = (startUnit - 1).coerceAtLeast(1)
                                startUnit = next
                                endUnit = (next + origSpan).coerceIn(next, maxUnit)
                            },
                            onInc = {
                                val next = (startUnit + 1).coerceAtMost(maxUnit)
                                startUnit = next
                                endUnit = (next + origSpan).coerceIn(next, maxUnit)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        CompactStepper(
                            label = "结束节",
                            valueText = "第$endUnit 节",
                            canDec = endUnit > startUnit,
                            canInc = endUnit < maxUnit,
                            onDec = { endUnit = (endUnit - 1).coerceAtLeast(startUnit) },
                            onInc = { endUnit = (endUnit + 1).coerceAtMost(maxUnit) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    val clockText = listOfNotNull(
                        periodMap[startUnit]?.startText,
                        periodMap[endUnit]?.endText,
                    ).takeIf { it.size == 2 }?.joinToString(" – ")
                    if (clockText != null) {
                        Text(
                            text = "对应时间：$clockText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (conflicts.isNotEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            val names = conflicts.joinToString("、") {
                                "《${it.courseName}》(${formatUnits(it.startUnit, it.endUnit)})"
                            }
                            Text(
                                text = "提醒：目标时段已有 $names（仍可保存调课）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = newRoom,
                        onValueChange = { newRoom = it.take(30) },
                        label = { Text("新教室（留空保持原教室）") },
                        placeholder = { Text(session.roomText ?: "例如：常青教1-203") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = "设为停课后，本节课会从课表网格、今日页、桌面小组件、灵动岛/免打扰提醒与导出中隐藏，随时可在「调课管理」恢复。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(40) },
                    label = { Text("备注（可选）") },
                    placeholder = { Text(if (cancelled) "例如：放假停课 / 老师停课" else "例如：老师调课 / 补课") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        cancelled,
                        targetWeek,
                        targetWeekday,
                        startUnit,
                        endUnit,
                        newRoom.trim().takeIf { it.isNotEmpty() },
                        note.trim().takeIf { it.isNotEmpty() },
                    )
                },
            ) {
                Text(if (cancelled) "确认停课" else "保存调课")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (existingReschedule != null && onRevert != null) {
                    TextButton(onClick = { onRevert(existingReschedule.id) }) {
                        Text("恢复原安排", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RescheduleManagerDialog(
    reschedules: List<CourseReschedule>,
    allSessions: List<Session>,
    availableWeeks: List<Int>,
    currentWeek: Int,
    onDismiss: () -> Unit,
    onApplyWholeDay: (
        fromWeek: Int,
        fromWeekday: Int,
        toWeek: Int,
        toWeekday: Int,
        mode: WholeDayRescheduleMode,
        note: String?,
    ) -> Unit,
    onRevertOne: (String) -> Unit,
    onRevertBatch: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    val minWeek = availableWeeks.minOrNull() ?: 1
    val maxWeek = maxOf(availableWeeks.maxOrNull() ?: 20, currentWeek)

    // 默认：有记录时先看记录，无记录时可直接进入「按天调休」
    var tab by remember { mutableIntStateOf(if (reschedules.isEmpty()) 1 else 0) }
    var confirmClear by remember { mutableStateOf(false) }

    var dayMode by remember { mutableStateOf(WholeDayRescheduleMode.MOVE) }
    var fromWeek by remember { mutableIntStateOf(currentWeek.coerceIn(minWeek, maxWeek)) }
    var fromWeekday by remember { mutableIntStateOf(1) }
    var toWeek by remember { mutableIntStateOf(currentWeek.coerceIn(minWeek, maxWeek)) }
    var toWeekday by remember { mutableIntStateOf(6) }
    var dayNote by remember { mutableStateOf("") }

    val sourceSessions = remember(allSessions, fromWeek, fromWeekday) {
        allSessions
            .filter { it.source != "custom" && it.weekIndex == fromWeek && it.weekday == fromWeekday }
            .sortedBy { it.startUnit }
    }
    val targetSessions = remember(allSessions, dayMode, toWeek, toWeekday) {
        if (dayMode != WholeDayRescheduleMode.MOVE) {
            emptyList()
        } else {
            allSessions
                .filter { it.weekIndex == toWeek && it.weekday == toWeekday }
                .sortedBy { it.startUnit }
        }
    }
    val sameDay = dayMode == WholeDayRescheduleMode.MOVE && fromWeek == toWeek && fromWeekday == toWeekday
    val canApplyDay = sourceSessions.isNotEmpty() && !sameDay

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("调课管理与调休") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = tab == 0,
                        onClick = { tab = 0; confirmClear = false },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("调课记录 (${reschedules.size})") }
                    SegmentedButton(
                        selected = tab == 1,
                        onClick = { tab = 1; confirmClear = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("按天调休") }
                }

                if (tab == 0) {
                    if (reschedules.isEmpty()) {
                        Text(
                            text = "当前学期暂无调课或停课记录。",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "· 单节调课：在课表网格点击任意课程块 →「调课 / 停课」\n" +
                                "· 节假日调休/放假：切换到上方「按天调休」一次性挪课或整天停课\n" +
                                "· 所有调整仅保存于本机，重导课表自动保留，可随时恢复。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val batches = reschedules
                            .filter { it.batchId != null }
                            .groupBy { it.batchId!! }
                            .entries
                            .sortedByDescending { entry -> entry.value.maxOf { it.updatedAt } }
                        val singles = reschedules
                            .filter { it.batchId == null }
                            .sortedByDescending { it.updatedAt }

                        batches.forEach { (batchId, items) ->
                            val head = items.first()
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = head.batchLabel ?: "整天调休",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            val subtitle = buildString {
                                                append("共 ${items.size} 节课")
                                                head.note?.let { append(" · $it") }
                                            }
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        TextButton(onClick = { onRevertBatch(batchId) }) {
                                            Text("恢复整天")
                                        }
                                    }
                                    HorizontalDivider()
                                    items.sortedBy { it.origStartUnit }.forEach { item ->
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "${item.courseName}（${formatUnits(item.origStartUnit, item.origEndUnit)}）",
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            TextButton(onClick = { onRevertOne(item.id) }) {
                                                Text("恢复", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        singles.forEach { item ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = item.courseName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "原：第${item.origWeekIndex}周 周${CourseRescheduleEngine.weekdayZh(item.origWeekday)} " +
                                                formatUnits(item.origStartUnit, item.origEndUnit),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = if (item.cancelled) {
                                                "已设为停课"
                                            } else {
                                                buildString {
                                                    append("调至：第${item.newWeekIndex}周 周${CourseRescheduleEngine.weekdayZh(item.newWeekday)} ")
                                                    append(formatUnits(item.newStartUnit, item.newEndUnit))
                                                    if (!item.newRoom.isNullOrBlank()) append(" · ${item.newRoom}")
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (item.cancelled) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                        )
                                        item.note?.let { n ->
                                            Text(
                                                text = "备注：$n",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    TextButton(onClick = { onRevertOne(item.id) }) { Text("恢复") }
                                }
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                onClick = {
                                    if (confirmClear) {
                                        confirmClear = false
                                        onClearAll()
                                    } else {
                                        confirmClear = true
                                    }
                                },
                            ) {
                                Text(
                                    text = if (confirmClear) "再点一次确认全部恢复" else "全部恢复默认",
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                } else {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = dayMode == WholeDayRescheduleMode.MOVE,
                            onClick = { dayMode = WholeDayRescheduleMode.MOVE },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("整天挪课（补课）") }
                        SegmentedButton(
                            selected = dayMode == WholeDayRescheduleMode.CANCEL,
                            onClick = { dayMode = WholeDayRescheduleMode.CANCEL },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("全天停课（放假）") }
                    }

                    Text("原上课日期", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    StepperRow(
                        label = "教学周",
                        valueText = "第 $fromWeek 周",
                        canDec = fromWeek > minWeek,
                        canInc = fromWeek < maxWeek,
                        onDec = { fromWeek = (fromWeek - 1).coerceAtLeast(minWeek) },
                        onInc = { fromWeek = (fromWeek + 1).coerceAtMost(maxWeek) },
                    )
                    WeekdayChipRow(selected = fromWeekday, onSelect = { fromWeekday = it })

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val previewText = if (sourceSessions.isEmpty()) {
                            "第${fromWeek}周周${CourseRescheduleEngine.weekdayZh(fromWeekday)}暂无学校课程"
                        } else {
                            "共 ${sourceSessions.size} 节课：" + sourceSessions.joinToString("、") {
                                "${it.courseName}(${formatUnits(it.startUnit, it.endUnit)})"
                            }
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }

                    if (dayMode == WholeDayRescheduleMode.MOVE) {
                        HorizontalDivider()
                        Text("目标上课日期", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        StepperRow(
                            label = "教学周",
                            valueText = "第 $toWeek 周",
                            canDec = toWeek > minWeek,
                            canInc = toWeek < maxWeek,
                            onDec = { toWeek = (toWeek - 1).coerceAtLeast(minWeek) },
                            onInc = { toWeek = (toWeek + 1).coerceAtMost(maxWeek) },
                        )
                        WeekdayChipRow(selected = toWeekday, onSelect = { toWeekday = it })

                        if (sameDay) {
                            Text(
                                text = "目标日期与原日期相同，请选择其他日期。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else if (targetSessions.isNotEmpty()) {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "提醒：目标日期已有 ${targetSessions.size} 节课（" +
                                        targetSessions.joinToString("、") { it.courseName } + "），仍可执行调休。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = dayNote,
                        onValueChange = { dayNote = it.take(40) },
                        label = { Text("调休说明（可选）") },
                        placeholder = {
                            Text(
                                if (dayMode == WholeDayRescheduleMode.MOVE) "例如：国庆调休补课" else "例如：五一放假",
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            if (tab == 1) {
                Button(
                    enabled = canApplyDay,
                    onClick = {
                        onApplyWholeDay(
                            fromWeek,
                            fromWeekday,
                            toWeek,
                            toWeekday,
                            dayMode,
                            dayNote.trim().takeIf { it.isNotEmpty() },
                        )
                        tab = 0
                        dayNote = ""
                    },
                ) {
                    Text(
                        if (dayMode == WholeDayRescheduleMode.MOVE) {
                            "确认调休（${sourceSessions.size}节）"
                        } else {
                            "确认停课（${sourceSessions.size}节）"
                        },
                    )
                }
            } else {
                TextButton(onClick = onDismiss) { Text("完成") }
            }
        },
        dismissButton = {
            if (tab == 1) {
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    canDec: Boolean,
    canInc: Boolean,
    onDec: () -> Unit,
    onInc: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = onDec, enabled = canDec, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Remove, contentDescription = "减", modifier = Modifier.size(18.dp))
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        IconButton(onClick = onInc, enabled = canInc, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Add, contentDescription = "加", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun CompactStepper(
    label: String,
    valueText: String,
    canDec: Boolean,
    canInc: Boolean,
    onDec: () -> Unit,
    onInc: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDec, enabled = canDec, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Filled.Remove, contentDescription = "减", modifier = Modifier.size(16.dp))
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            IconButton(onClick = onInc, enabled = canInc, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Filled.Add, contentDescription = "加", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun WeekdayChipRow(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        (1..7).forEach { day ->
            val active = day == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .clickable { onSelect(day) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = CourseRescheduleEngine.weekdayZh(day),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

private fun formatUnits(startUnit: Int, endUnit: Int): String =
    if (startUnit == endUnit) "第${startUnit}节" else "${startUnit}-${endUnit}节"
