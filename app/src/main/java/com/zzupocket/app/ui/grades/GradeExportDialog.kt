package com.zzupocket.app.ui.grades

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zzupocket.app.data.whpu.GradeExportFormat
import com.zzupocket.app.data.whpu.GradeFilter
import com.zzupocket.app.data.whpu.WhpuGradeExporter
import com.zzupocket.app.data.whpu.WhpuGradeGpaCalculator
import com.zzupocket.app.data.whpu.WhpuGradesSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GradeExportDialog(
    currentSnapshot: WhpuGradesSnapshot?,
    allSnapshots: List<WhpuGradesSnapshot>,
    initialAllTerms: Boolean,
    initialFilter: GradeFilter,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val nonEmptySnapshots = remember(allSnapshots) { allSnapshots.filter { it.grades.isNotEmpty() } }
    var useAllTerms by remember {
        mutableStateOf(if (currentSnapshot == null || currentSnapshot.grades.isEmpty()) true else initialAllTerms)
    }
    var filter by remember { mutableStateOf(initialFilter) }
    var format by remember { mutableStateOf(GradeExportFormat.CSV) }
    var busy by remember { mutableStateOf(false) }
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scopeLabel = remember(useAllTerms, currentSnapshot, nonEmptySnapshots) {
        if (useAllTerms) {
            "全部已缓存学期（共 ${nonEmptySnapshots.size} 个学期）"
        } else {
            currentSnapshot?.let { WhpuGradeGpaCalculator.termLabel(it.term) } ?: "当前学期"
        }
    }
    val summary = remember(useAllTerms, currentSnapshot, allSnapshots, filter) {
        if (useAllTerms) {
            WhpuGradeGpaCalculator.calculate(allSnapshots, filter)
        } else {
            WhpuGradeGpaCalculator.calculateForTerm(currentSnapshot, allSnapshots, filter)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        resultMessage = null
        errorMessage = null
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.Default) {
                    when (format) {
                        GradeExportFormat.CSV ->
                            WhpuGradeExporter.toCsv(summary, scopeLabel, filter).toByteArray(Charsets.UTF_8)
                        GradeExportFormat.PNG ->
                            GradeSummaryImageRenderer.renderPng(summary, scopeLabel, filter)
                        GradeExportFormat.TXT ->
                            WhpuGradeExporter.toPlainText(summary, scopeLabel, filter).toByteArray(Charsets.UTF_8)
                        GradeExportFormat.JSON ->
                            WhpuGradeExporter.toJson(summary, scopeLabel, filter).toByteArray(Charsets.UTF_8)
                    }
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: error("无法打开目标文件")
                }
            }.onSuccess {
                resultMessage = "已成功导出 ${format.label}（${summary.courseCount} 门课程，GPA ${WhpuGradeGpaCalculator.formatGpa(summary.gpa, 2)}）。"
            }.onFailure { err ->
                errorMessage = "导出失败：${err.message ?: "请检查存储权限或重试"}"
            }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("导出成绩总汇") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (nonEmptySnapshots.isEmpty()) {
                    Text(
                        text = "本机暂无已出分的成绩数据。请先刷新至少一个有成绩的学期。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text("导出范围", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !useAllTerms,
                            enabled = currentSnapshot != null && currentSnapshot.grades.isNotEmpty() && !busy,
                            onClick = { useAllTerms = false; resultMessage = null; errorMessage = null },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("当前学期") }
                        SegmentedButton(
                            selected = useAllTerms,
                            enabled = !busy,
                            onClick = { useAllTerms = true; resultMessage = null; errorMessage = null },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("全部已缓存 (${nonEmptySnapshots.size})") }
                    }

                    Text("课程筛选口径", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GradeFilter.entries.forEach { item ->
                            FilterChip(
                                selected = filter == item,
                                enabled = !busy,
                                onClick = { filter = item; resultMessage = null; errorMessage = null },
                                label = { Text(item.label) },
                            )
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "预览：GPA ${WhpuGradeGpaCalculator.formatGpa(summary.gpa, 4)} · " +
                                    "加权 ${WhpuGradeGpaCalculator.formatScore(summary.weightedAverageScore)} · " +
                                    "${WhpuGradeGpaCalculator.formatCredits(summary.totalCredits)} 学分",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            val dedupHint = if (summary.deduplicatedRecordCount > 0) {
                                "，已去重 ${summary.deduplicatedRecordCount} 条补考/重修"
                            } else {
                                ""
                            }
                            Text(
                                text = "共 ${summary.terms.size} 个学期、${summary.courseCount} 门课程（计入 GPA ${summary.countedCourseCount} 门$dedupHint）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }

                    HorizontalDivider()
                    Text("选择导出格式", style = MaterialTheme.typography.labelLarge)
                    GradeExportFormat.entries.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !busy) { format = item; resultMessage = null; errorMessage = null }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = format == item,
                                enabled = !busy,
                                onClick = { format = item; resultMessage = null; errorMessage = null },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = item.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    resultMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    errorMessage?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        },
        confirmButton = {
            if (nonEmptySnapshots.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        enabled = !busy && summary.courseCount > 0,
                        onClick = {
                            val text = WhpuGradeExporter.toPlainText(summary, scopeLabel, filter)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("WHPU 成绩总汇", text))
                            resultMessage = "已复制文本汇总到剪贴板，可直接粘贴发送。"
                            errorMessage = null
                        },
                    ) { Text("复制汇总") }
                    Button(
                        enabled = !busy && summary.courseCount > 0,
                        onClick = {
                            val name = WhpuGradeExporter.suggestedFileName(summary, scopeLabel, format)
                            saveLauncher.launch(name)
                        },
                    ) { Text(if (busy) "导出中…" else "保存文件") }
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("关闭") }
        },
    )
}
