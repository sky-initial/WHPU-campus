package com.zzupocket.app.ui.schedule

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.core.WeekMath
import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.data.repo.ScheduleRepository
import com.zzupocket.app.data.whpu.ScheduleExportBundle
import com.zzupocket.app.data.whpu.ScheduleExportFormat
import com.zzupocket.app.data.whpu.ScheduleExportOptions
import com.zzupocket.app.data.whpu.ScheduleExporter
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.WhpuTerm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleExportDialog(
    onDismiss: () -> Unit,
    initialFormat: ScheduleExportFormat = ScheduleExportFormat.ICS,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var bundle by remember { mutableStateOf<ScheduleExportBundle?>(null) }
    var showWeekend by remember { mutableStateOf(true) }
    var availableWeeks by remember { mutableStateOf(listOf(1)) }
    var selectedWeek by remember { mutableIntStateOf(1) }

    var format by remember { mutableStateOf(initialFormat) }
    var includeCourses by remember { mutableStateOf(true) }
    var includeCustom by remember { mutableStateOf(true) }
    var includeExams by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            val repo = AppGraph.scheduleRepository
            val semester = repo.currentSemester() ?: repo.semesters().firstOrNull()
            if (semester == null) return@withContext null
            val weekSettings = AppGraph.uiPrefsStore.weekSettings(semester.id)
            val periods = repo.periodsForSemester(semester.id)
            val sessions = repo.sessionsOfSemester(semester.id)
            val term = WhpuTerm.fromSemesterId(semester.id)
            val exams = term?.let { AppGraph.whpuExamRepository.cached(it)?.exams }.orEmpty()
            val prefs = AppGraph.uiPrefsStore.flow.first()
            val maxWeek = maxOf(
                weekSettings.totalWeeks ?: 0,
                sessions.maxOfOrNull { it.weekIndex } ?: 0,
                18,
            ).coerceAtMost(30)
            val curWeek = weekSettings.weekOneStart
                ?.let { WeekMath.weekIndexAt(it, WhpuCalendar.today()) }
                ?.coerceIn(1, maxWeek) ?: 1
            Triple(
                ScheduleExportBundle(
                    semesterName = semester.nameZh,
                    semesterId = semester.id,
                    weekSettings = weekSettings,
                    periods = periods,
                    sessions = sessions,
                    exams = exams,
                ),
                prefs.showWeekend,
                (1..maxWeek).toList() to curWeek,
            )
        }
        if (loaded != null) {
            bundle = loaded.first
            showWeekend = loaded.second
            availableWeeks = loaded.third.first
            selectedWeek = loaded.third.second
        }
        loading = false
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val currentBundle = bundle
        if (uri == null || currentBundle == null) return@rememberLauncherForActivityResult
        busy = true
        resultMessage = null
        errorMessage = null
        val options = ScheduleExportOptions(
            includeCourses = includeCourses,
            includeCustom = includeCustom,
            includeExams = includeExams,
        )
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: error("无法写入所选文件")
                    out.use { stream ->
                        when (format) {
                            ScheduleExportFormat.ICS -> {
                                val ics = ScheduleExporter.toIcs(currentBundle, options)
                                stream.write(ics.content.toByteArray(Charsets.UTF_8))
                                val skipNote = if (ics.skippedCount > 0) "（另有 ${ics.skippedCount} 条缺少日期或时间已跳过）" else ""
                                "已导出 ${ics.eventCount} 条日程到日历文件$skipNote。"
                            }
                            ScheduleExportFormat.JSON -> {
                                val text = ScheduleExporter.toJson(currentBundle, options)
                                stream.write(text.toByteArray(Charsets.UTF_8))
                                "已导出结构化 JSON 备份文件。"
                            }
                            ScheduleExportFormat.PNG -> {
                                val ok = ScheduleImageRenderer.writeWeekPng(
                                    stream,
                                    currentBundle,
                                    options,
                                    selectedWeek,
                                    showWeekend,
                                )
                                require(ok) { "生成课表图片失败" }
                                "已导出第 $selectedWeek 周课表高清图片。"
                            }
                        }
                    }
                }
            }
            busy = false
            outcome.onSuccess { resultMessage = it }
                .onFailure { errorMessage = it.message ?: "导出失败，请重试。" }
        }
    }

    val currentBundle = bundle
    val courseCount = currentBundle?.sessions?.count { it.source != ScheduleRepository.SOURCE_CUSTOM } ?: 0
    val customCount = currentBundle?.sessions?.count { it.source == ScheduleRepository.SOURCE_CUSTOM } ?: 0
    val examCount = currentBundle?.exams?.size ?: 0
    val hasSelection = when (format) {
        ScheduleExportFormat.PNG -> includeCourses || includeCustom
        else -> includeCourses || includeCustom || includeExams
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("导出课表与日程") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (loading) {
                    Text("正在读取当前学期课表与日程…", style = MaterialTheme.typography.bodyMedium)
                } else if (currentBundle == null) {
                    Text("当前没有可导出的学期课表数据。", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(
                        text = "当前学期：${currentBundle.semesterName}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (format == ScheduleExportFormat.ICS && currentBundle.weekSettings.weekOneStart == null) {
                        Text(
                            text = "提示：尚未设置第一周开学日期，仅带明确日期的日程与考试可写入 .ics；建议先在课表设置中确认第一周日期。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Text("选择导出格式", style = MaterialTheme.typography.titleSmall)
                    ScheduleExportFormat.entries.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !busy) { format = item }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = format == item,
                                onClick = { if (!busy) format = item },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    item.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    HorizontalDivider()
                    Text("选择导出内容", style = MaterialTheme.typography.titleSmall)
                    CheckOptionRow(
                        label = "学校课程（$courseCount 条排课）",
                        checked = includeCourses,
                        enabled = !busy,
                        onCheckedChange = { includeCourses = it },
                    )
                    CheckOptionRow(
                        label = "自定义日程（$customCount 条）",
                        checked = includeCustom,
                        enabled = !busy,
                        onCheckedChange = { includeCustom = it },
                    )
                    if (format != ScheduleExportFormat.PNG) {
                        CheckOptionRow(
                            label = "考试安排（含手动添加，$examCount 条）",
                            checked = includeExams,
                            enabled = !busy,
                            onCheckedChange = { includeExams = it },
                        )
                    }

                    if (format == ScheduleExportFormat.PNG) {
                        HorizontalDivider()
                        Text("选择要生成图片的教学周", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            availableWeeks.forEach { w ->
                                FilterChip(
                                    selected = selectedWeek == w,
                                    onClick = { if (!busy) selectedWeek = w },
                                    label = { Text("第${w}周") },
                                )
                            }
                        }
                    }

                    resultMessage?.let {
                        Spacer(Modifier.height(2.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    errorMessage?.let {
                        Spacer(Modifier.height(2.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("关闭") }
        },
        confirmButton = {
            Button(
                enabled = !loading && !busy && currentBundle != null && hasSelection,
                onClick = {
                    val b = currentBundle ?: return@Button
                    val suggested = ScheduleExporter.suggestedFileName(b.semesterName, format, selectedWeek)
                    saveLauncher.launch(suggested)
                },
            ) {
                Text(if (busy) "正在导出…" else "选择位置并导出")
            }
        },
    )
}

@Composable
private fun CheckOptionRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
