package com.zzupocket.app.ui.exams

import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.*
import com.zzupocket.app.ui.components.WhpuTermSelector
import com.zzupocket.app.ui.components.whpuQueryTermViewModel
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.login.WhpuAccountChangeDialog
import com.zzupocket.app.ui.schedule.ScheduleExportDialog
import com.zzupocket.app.ui.widget.Widgets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WhpuExamScreen(onBack: () -> Unit, onLogin: () -> Unit, preferCurrentTerm: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val termViewModel = whpuQueryTermViewModel(WhpuQuery.EXAMS, preferCurrentTerm)
    val selection by termViewModel.state.collectAsStateWithLifecycle()
    val term = selection.term
    val repository = AppGraph.whpuExamRepository
    val cacheFlow = remember(term) { repository.observe(term) }
    val cached by cacheFlow.collectAsStateWithLifecycle(initialValue = null)
    val snapshot = cached?.takeIf { it.term == term }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var accountChange by remember { mutableStateOf<WhpuAcademicException.AccountChangeRequired?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExam by remember { mutableStateOf<WhpuExam?>(null) }
    var deletingExam by remember { mutableStateOf<WhpuExam?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(WhpuCalendar.zone) }

    fun refresh(replace: Boolean = false, legacyAccount: WhpuAccountId? = null) {
        val selected = term
        AppGraph.whpuSessionManager.acceptBrowserSession(
            CookieManager.getInstance().getCookie(WhpuWebPolicy.SCHEDULE), WebSettings.getDefaultUserAgent(context),
            CookieManager.getInstance().getCookie(WhpuWebPolicy.GRADES),
            CookieManager.getInstance().getCookie(WhpuWebPolicy.EXAMS),
        )
        busy = true
        message = "正在读取完整学期考试安排…"
        job = scope.launch {
            try {
                val result = repository.refresh(selected, replace, legacyAccount)
                job = null
                val schoolCount = result.exams.count { !it.isManual }
                val manualCount = result.exams.count { it.isManual }
                message = if (manualCount > 0) {
                    "已同步 $schoolCount 条学校考试，保留 $manualCount 条手动考试，可离线查看。"
                } else {
                    "已保存 $schoolCount 条考试安排，可离线查看。"
                }
                runCatching { Widgets.refreshAll(context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuAcademicException.AccountChangeRequired) {
                accountChange = e
                message = "尚未替换本机数据。"
            } catch (e: Exception) {
                message = when (e) {
                    is WhpuAcademicException.SessionExpired -> "登录尚未完成或已过期，请点击“学校登录”。"
                    is WhpuAcademicException.MissingAccount -> "学校响应缺少账号信息，暂不能确认考试安排归属。"
                    is WhpuAcademicException.SessionChanged -> "登录状态已变化，请重新刷新。"
                    is WhpuAcademicException.Forbidden -> "学校拒绝了查询请求，请稍后重试。"
                    is WhpuAcademicException.Network -> "网络连接失败，请检查网络后重试。"
                    is WhpuAcademicException.Http -> "学校服务暂不可用（${e.code}）。"
                    is WhpuAcademicException.Parse, is IllegalArgumentException -> "考试安排响应不完整或格式暂不支持，请稍后重试。"
                    else -> "考试安排保存失败，请重试。"
                } + " 原缓存保留。"
            } finally { busy = false }
        }
    }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    LaunchedEffect(term) { message = null }
    accountChange?.let { change ->
        WhpuAccountChangeDialog(change.legacyCache, onConfirm = { accountChange = null; refresh(true) },
            onDismiss = { accountChange = null; message = "已保留原数据。" }, onBindLegacy = change.account?.let { account ->
                { accountChange = null; refresh(legacyAccount = account) }
            })
    }
    if (showAddDialog || editingExam != null) {
        val target = editingExam
        ManualExamEditorDialog(
            initial = target,
            onDismiss = { showAddDialog = false; editingExam = null },
            onSave = { name, date, start, end, location, campus, remark ->
                scope.launch {
                    if (target?.manualId != null) {
                        repository.updateManualExam(term, target.manualId, name, date, start, end, location, campus, remark)
                        message = "已更新手动考试「$name」。"
                    } else {
                        repository.addManualExam(term, name, date, start, end, location, campus, remark)
                        message = "已添加手动考试「$name」，已同步显示在课表、今日页与考前提醒/免打扰。"
                    }
                    runCatching { Widgets.refreshAll(context) }
                    showAddDialog = false
                    editingExam = null
                }
            },
        )
    }
    deletingExam?.let { exam ->
        AlertDialog(
            onDismissRequest = { deletingExam = null },
            title = { Text("删除手动考试？") },
            text = { Text("将移除手动添加的「${exam.courseName}」，不影响学校教务同步数据。") },
            dismissButton = { TextButton(onClick = { deletingExam = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    val id = exam.manualId
                    deletingExam = null
                    if (id != null) {
                        scope.launch {
                            repository.deleteManualExam(term, id)
                            message = "已删除手动考试「${exam.courseName}」。"
                            runCatching { Widgets.refreshAll(context) }
                        }
                    }
                }) { Text("删除") }
            },
        )
    }
    if (showExportDialog) {
        ScheduleExportDialog(onDismiss = { showExportDialog = false })
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("考试安排") },
            navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
            actions = {
                TextButton(enabled = !busy && selection.enabled, onClick = { showAddDialog = true }) {
                    Text("添加考试")
                }
                TextButton(enabled = !busy, onClick = { showExportDialog = true }) {
                    Text("导出")
                }
            },
        )
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                WhpuTermSelector(term, enabled = !busy && selection.enabled, onSelect = termViewModel::select)
                selection.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    if (!selection.loaded) TextButton(onClick = termViewModel::load) { Text("重试") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { refresh() }, enabled = !busy && selection.enabled) { Text(if (busy) "刷新中…" else "刷新考试安排") }
                    OutlinedButton(onClick = { showAddDialog = true }, enabled = !busy && selection.enabled) { Text("手动添加考试") }
                    TextButton(onClick = onLogin, enabled = !busy && selection.enabled) { Text("学校登录 / 换账号") }
                    if (job?.isActive == true) TextButton(onClick = {
                        job?.cancel(); message = "已取消刷新，原缓存保留。"
                    }) { Text("取消刷新") }
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
            }
            item {
                if (!selection.loaded) {
                    Text("正在恢复学期选择…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (snapshot == null) {
                    Text("本学期尚无考试安排。可登录学校刷新，或直接点「手动添加考试」自行录入。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val manualCount = snapshot.exams.count { it.isManual }
                    val schoolCount = snapshot.exams.size - manualCount
                    val summary = when {
                        manualCount > 0 && schoolCount > 0 -> "考试安排 · 学校 $schoolCount 条 + 手动 $manualCount 条"
                        manualCount > 0 -> "手动考试 · 本地保存 · $manualCount 条"
                        else -> "学校考试 · 本地缓存 · $schoolCount 条"
                    }
                    Text(summary, style = MaterialTheme.typography.titleSmall)
                    Text("更新于 ${dateFormat.format(Instant.ofEpochMilli(snapshot.fetchedAt))}（北京时间）",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (snapshot.exams.isEmpty()) Text("学校本次查询返回本学期暂无考试安排。", modifier = Modifier.padding(top = 12.dp))
                }
            }
            items(snapshot?.exams.orEmpty().takeIf { selection.loaded }.orEmpty()) { exam ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(exam.courseName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (exam.isManual) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        "手动添加",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(exam.timeText ?: "时间未公布", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Text("考场：${exam.location ?: "未公布"}")
                        exam.campus?.let { Text("考试校区：$it") }
                        if (!exam.isManual) {
                            exam.examName?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        exam.mode?.let { Text("考试方式：$it") }
                        exam.assessment?.let { Text("考核方式：$it") }
                        exam.retake?.takeIf { it != "否" }?.let { Text("重修：$it") }
                        exam.remark?.let { Text("备注：$it") }
                        exam.courseCode?.let { Text("课程代码：$it", style = MaterialTheme.typography.bodySmall) }
                        if (exam.isManual) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { editingExam = exam }) { Text("编辑") }
                                TextButton(onClick = { deletingExam = exam }) { Text("删除") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualExamEditorDialog(
    initial: WhpuExam?,
    onDismiss: () -> Unit,
    onSave: (
        courseName: String,
        date: LocalDate,
        start: LocalTime,
        end: LocalTime,
        location: String?,
        campus: String?,
        remark: String?,
    ) -> Unit,
) {
    val parsedInitial = remember(initial) { WhpuExamAgenda.parseTime(initial?.timeText) }
    val today = remember { WhpuCalendar.today() }
    var courseName by remember(initial) { mutableStateOf(initial?.courseName.orEmpty()) }
    var dateText by remember(initial) { mutableStateOf((parsedInitial?.date ?: today).toString()) }
    var startText by remember(initial) { mutableStateOf(parsedInitial?.start?.toString() ?: "09:00") }
    var endText by remember(initial) { mutableStateOf(parsedInitial?.end?.toString() ?: "11:00") }
    var location by remember(initial) { mutableStateOf(initial?.location.orEmpty()) }
    var campus by remember(initial) { mutableStateOf(initial?.campus.orEmpty()) }
    var remark by remember(initial) { mutableStateOf(initial?.remark.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "手动添加考试日程" else "编辑手动考试") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = courseName,
                    onValueChange = { courseName = it; error = null },
                    label = { Text("考试科目 / 名称 *") },
                    placeholder = { Text("如：高等数学期末考试") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it.trim(); error = null },
                    label = { Text("考试日期 (YYYY-MM-DD) *") },
                    placeholder = { Text("如：2026-12-25") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("今天" to today, "明天" to today.plusDays(1), "一周后" to today.plusDays(7)).forEach { (label, d) ->
                        AssistChip(onClick = { dateText = d.toString(); error = null }, label = { Text(label) })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it.trim(); error = null },
                        label = { Text("开始时间 *") },
                        placeholder = { Text("09:00") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = { endText = it.trim(); error = null },
                        label = { Text("结束时间 *") },
                        placeholder = { Text("11:00") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("考场 / 地点（可选）") },
                    placeholder = { Text("如：崇德楼 302") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = campus,
                    onValueChange = { campus = it },
                    label = { Text("校区（可选）") },
                    placeholder = { Text("金银湖 / 常青") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("金银湖", "常青").forEach { item ->
                        AssistChip(onClick = { campus = item }, label = { Text(item) })
                    }
                }
                OutlinedTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = { Text("备注（可选）") },
                    placeholder = { Text("如：座位号、开卷、带计算器") },
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            Button(onClick = {
                val cleanName = courseName.trim()
                val parsedDate = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                val parsedStart = parseClock(startText)
                val parsedEnd = parseClock(endText)
                when {
                    cleanName.isEmpty() -> error = "请输入考试科目或名称。"
                    parsedDate == null -> error = "日期格式不正确，请使用 YYYY-MM-DD（如 2026-12-25）。"
                    parsedStart == null || parsedEnd == null -> error = "时间格式不正确，请使用 HH:mm（如 09:00）。"
                    parsedEnd <= parsedStart -> error = "结束时间必须晚于开始时间。"
                    else -> onSave(cleanName, parsedDate, parsedStart, parsedEnd, location, campus, remark)
                }
            }) { Text("保存") }
        },
    )
}

private fun parseClock(raw: String): LocalTime? {
    val normalized = raw.trim().replace('：', ':')
    val parts = normalized.split(':')
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return runCatching { LocalTime.of(h, m) }.getOrNull()
}
