package com.zzupocket.app.ui.exams

import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.WhpuAcademicException
import com.zzupocket.app.data.whpu.WhpuAccountId
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.WhpuExam
import com.zzupocket.app.data.whpu.WhpuExamAgenda
import com.zzupocket.app.data.whpu.WhpuQuery
import com.zzupocket.app.data.whpu.WhpuWebPolicy
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.EmptyStateCard
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.InlineMessageBanner
import com.zzupocket.app.ui.components.NumberWheel
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.SharedKeys
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.WhpuTermSelector
import com.zzupocket.app.ui.components.sharedBoundsIfAvailable
import com.zzupocket.app.ui.components.whpuQueryTermViewModel
import com.zzupocket.app.ui.login.WhpuAccountChangeDialog
import com.zzupocket.app.ui.schedule.ScheduleExportDialog
import com.zzupocket.app.ui.theme.tabular
import com.zzupocket.app.ui.widget.Widgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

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
    val today = remember { WhpuCalendar.today() }

    fun refresh(replace: Boolean = false, legacyAccount: WhpuAccountId? = null) {
        val selected = term
        AppGraph.whpuSessionManager.acceptBrowserSession(
            CookieManager.getInstance().getCookie(WhpuWebPolicy.SCHEDULE),
            WebSettings.getDefaultUserAgent(context),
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
            } finally {
                busy = false
            }
        }
    }

    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    LaunchedEffect(term) { message = null }

    accountChange?.let { change ->
        WhpuAccountChangeDialog(
            change.legacyCache,
            onConfirm = { accountChange = null; refresh(true) },
            onDismiss = { accountChange = null; message = "已保留原数据。" },
            onBindLegacy = change.account?.let { account ->
                { accountChange = null; refresh(legacyAccount = account) }
            },
        )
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = "考试安排",
                onBack = onBack,
                centered = true,
                actions = {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    IconButton(enabled = !busy && selection.enabled, onClick = { showAddDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "添加考试")
                    }
                    IconButton(enabled = !busy, onClick = { showExportDialog = true }) {
                        Icon(Icons.Rounded.IosShare, contentDescription = "导出")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "controls") {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sharedBoundsIfAvailable(SharedKeys.EXAMS),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WhpuTermSelector(term, enabled = !busy && selection.enabled, onSelect = termViewModel::select)
                        selection.error?.let {
                            InlineMessageBanner(text = it, isError = true)
                            if (!selection.loaded) TextButton(onClick = termViewModel::load) { Text("重试") }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { refresh() },
                                enabled = !busy && selection.enabled,
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (busy) "刷新中…" else "刷新考试安排")
                            }
                            FilledTonalButton(
                                onClick = { showAddDialog = true },
                                enabled = !busy && selection.enabled,
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("手动添加考试")
                            }
                            OutlinedButton(
                                onClick = onLogin,
                                enabled = !busy && selection.enabled,
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("学校登录 / 换账号")
                            }
                            if (job?.isActive == true) {
                                TextButton(onClick = {
                                    job?.cancel()
                                    message = "已取消刷新，原缓存保留。"
                                }) { Text("取消刷新") }
                            }
                        }
                        message?.let { msg ->
                            InlineMessageBanner(
                                text = msg,
                                isError = msg.contains("失败") || msg.contains("过期") || msg.contains("不可用") || msg.contains("拒绝"),
                            )
                        }
                    }
                }
            }

            item(key = "status") {
                if (!selection.loaded) {
                    Text("正在恢复学期选择…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (snapshot == null) {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Rounded.EventNote,
                        title = "本学期尚无考试安排",
                        description = "可登录学校刷新，或直接点「手动添加考试」自行录入。",
                    )
                } else {
                    val manualCount = snapshot.exams.count { it.isManual }
                    val schoolCount = snapshot.exams.size - manualCount
                    val summary = when {
                        manualCount > 0 && schoolCount > 0 -> "考试安排 · 学校 $schoolCount 场 + 手动 $manualCount 场"
                        manualCount > 0 -> "手动考试 · 本地保存 · $manualCount 场"
                        else -> "学校考试 · 本地缓存 · $schoolCount 场"
                    }
                    SectionHeader(
                        title = summary,
                        trailing = {
                            Text(
                                text = dateFormat.format(Instant.ofEpochMilli(snapshot.fetchedAt)),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                    if (snapshot.exams.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.AutoMirrored.Rounded.EventNote,
                            title = "本学期暂无考试安排",
                            description = "学校本次查询返回暂无记录，你也可以右上角手动录入。",
                        )
                    }
                }
            }

            itemsIndexed(
                items = snapshot?.exams.orEmpty().takeIf { selection.loaded }.orEmpty(),
                key = { idx, e -> "${e.manualId ?: e.courseCode ?: e.courseName}:$idx" },
            ) { _, exam ->
                ExamItemCard(
                    exam = exam,
                    today = today,
                    onEdit = { editingExam = exam },
                    onDelete = { deletingExam = exam },
                )
            }
        }
    }
}

@Composable
private fun ExamItemCard(
    exam: WhpuExam,
    today: LocalDate,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val parsed = remember(exam.timeText) { WhpuExamAgenda.parseTime(exam.timeText) }
    val countdownLabel = remember(parsed, today) {
        parsed?.date?.let { d ->
            val diff = ChronoUnit.DAYS.between(today, d)
            when {
                diff < 0 -> "已结束"
                diff == 0L -> "今天"
                diff == 1L -> "明天"
                else -> "${diff} 天后"
            }
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = exam.courseName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (exam.isManual) {
                    StatusPill(
                        text = "手动添加",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (countdownLabel != null) {
                    StatusPill(
                        text = countdownLabel,
                        containerColor = if (countdownLabel == "今天" || countdownLabel == "明天") {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (countdownLabel == "今天" || countdownLabel == "明天") {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = exam.timeText ?: "时间未公布",
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                val place = buildString {
                    append(exam.location ?: "考场未公布")
                    exam.campus?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                }
                Text(
                    text = place,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            val meta = buildList {
                if (!exam.isManual) exam.examName?.takeIf { it.isNotBlank() }?.let { add(it) }
                exam.mode?.takeIf { it.isNotBlank() }?.let { add("方式：$it") }
                exam.assessment?.takeIf { it.isNotBlank() }?.let { add("考核：$it") }
                exam.retake?.takeIf { it != "否" }?.let { add("重修：$it") }
                exam.courseCode?.takeIf { it.isNotBlank() }?.let { add(it) }
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            exam.remark?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = "备注：$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (exam.isManual) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("编辑")
                    }
                    TextButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("删除")
                    }
                }
            }
        }
    }
}

private enum class ExamWheelSection {
    DATE,
    START,
    END,
}

private val EXAM_TIME_PRESETS = listOf(
    "08:30-10:30" to (LocalTime.of(8, 30) to LocalTime.of(10, 30)),
    "09:00-11:00" to (LocalTime.of(9, 0) to LocalTime.of(11, 0)),
    "14:00-16:00" to (LocalTime.of(14, 0) to LocalTime.of(16, 0)),
    "14:30-16:30" to (LocalTime.of(14, 30) to LocalTime.of(16, 30)),
    "19:00-21:00" to (LocalTime.of(19, 0) to LocalTime.of(21, 0)),
)

private val WEEKDAY_CN = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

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
    var selectedDate by remember(initial) { mutableStateOf(parsedInitial?.date ?: today) }
    var startTime by remember(initial) { mutableStateOf(parsedInitial?.start ?: LocalTime.of(9, 0)) }
    var endTime by remember(initial) { mutableStateOf(parsedInitial?.end ?: LocalTime.of(11, 0)) }
    var activeWheel by remember(initial) { mutableStateOf<ExamWheelSection?>(null) }
    var location by remember(initial) { mutableStateOf(initial?.location.orEmpty()) }
    var campus by remember(initial) { mutableStateOf(initial?.campus.orEmpty()) }
    var remark by remember(initial) { mutableStateOf(initial?.remark.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    val minYear = (today.year - 2).coerceAtLeast(2000)
    val maxYear = (today.year + 5).coerceAtMost(2199)
    val durationLabel = remember(startTime, endTime) { formatExamDuration(startTime, endTime) }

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

                // 考试日期（点击展开 年/月/日 滚轮）
                WheelSelectorCard(
                    label = "考试日期 *",
                    value = "$selectedDate · ${WEEKDAY_CN[selectedDate.dayOfWeek.value - 1]}",
                    expanded = activeWheel == ExamWheelSection.DATE,
                    leadingIcon = Icons.Rounded.CalendarMonth,
                    onClick = {
                        activeWheel = if (activeWheel == ExamWheelSection.DATE) null else ExamWheelSection.DATE
                        error = null
                    },
                )
                AnimatedVisibility(
                    visible = activeWheel == ExamWheelSection.DATE,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            NumberWheel(
                                label = "年",
                                value = selectedDate.year,
                                min = minYear,
                                max = maxYear,
                                modifier = Modifier.weight(1.2f),
                                enabled = true,
                                height = 124.dp,
                            ) {
                                selectedDate = selectedDate.withYear(it)
                                error = null
                            }
                            NumberWheel(
                                label = "月",
                                value = selectedDate.monthValue,
                                min = 1,
                                max = 12,
                                modifier = Modifier.weight(1f),
                                enabled = true,
                                twoDigits = true,
                                wrap = true,
                                height = 124.dp,
                            ) {
                                selectedDate = selectedDate.withMonth(it)
                                error = null
                            }
                            NumberWheel(
                                label = "日",
                                value = selectedDate.dayOfMonth,
                                min = 1,
                                max = selectedDate.lengthOfMonth(),
                                modifier = Modifier.weight(1f),
                                enabled = true,
                                twoDigits = true,
                                wrap = true,
                                height = 124.dp,
                            ) {
                                selectedDate = selectedDate.withDayOfMonth(it)
                                error = null
                            }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("今天" to today, "明天" to today.plusDays(1), "一周后" to today.plusDays(7)).forEach { (label, d) ->
                        AssistChip(onClick = { selectedDate = d; error = null }, label = { Text(label) })
                    }
                }

                // 开始 / 结束时间（点击分别展开 1 分钟精度 时/分 滚轮）
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WheelSelectorCard(
                        label = "开始时间 *",
                        value = formatClock(startTime),
                        expanded = activeWheel == ExamWheelSection.START,
                        leadingIcon = Icons.Rounded.Schedule,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            activeWheel = if (activeWheel == ExamWheelSection.START) null else ExamWheelSection.START
                            error = null
                        },
                    )
                    WheelSelectorCard(
                        label = "结束时间 *",
                        value = formatClock(endTime),
                        expanded = activeWheel == ExamWheelSection.END,
                        leadingIcon = Icons.Rounded.Schedule,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            activeWheel = if (activeWheel == ExamWheelSection.END) null else ExamWheelSection.END
                            error = null
                        },
                    )
                }
                Text(
                    text = durationLabel ?: "结束时间需晚于开始时间",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (durationLabel != null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
                AnimatedVisibility(
                    visible = activeWheel == ExamWheelSection.START || activeWheel == ExamWheelSection.END,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    val editingStart = activeWheel == ExamWheelSection.START
                    val current = if (editingStart) startTime else endTime
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = if (editingStart) "滑动选择开始时间" else "滑动选择结束时间",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NumberWheel(
                                    label = "时",
                                    value = current.hour,
                                    min = 0,
                                    max = 23,
                                    modifier = Modifier.weight(1f),
                                    enabled = true,
                                    twoDigits = true,
                                    wrap = true,
                                    height = 124.dp,
                                ) { newHour ->
                                    val updated = LocalTime.of(newHour, current.minute)
                                    if (editingStart) {
                                        startTime = updated
                                        endTime = adjustExamEndTime(updated, endTime)
                                    } else {
                                        endTime = updated
                                    }
                                    error = null
                                }
                                NumberWheel(
                                    label = "分",
                                    value = current.minute,
                                    min = 0,
                                    max = 59,
                                    modifier = Modifier.weight(1f),
                                    enabled = true,
                                    twoDigits = true,
                                    wrap = true,
                                    height = 124.dp,
                                ) { newMinute ->
                                    val updated = LocalTime.of(current.hour, newMinute)
                                    if (editingStart) {
                                        startTime = updated
                                        endTime = adjustExamEndTime(updated, endTime)
                                    } else {
                                        endTime = updated
                                    }
                                    error = null
                                }
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    EXAM_TIME_PRESETS.forEach { (label, pair) ->
                        AssistChip(
                            onClick = {
                                startTime = pair.first
                                endTime = pair.second
                                error = null
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall.tabular()) },
                        )
                    }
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
                when {
                    cleanName.isEmpty() -> error = "请输入考试科目或名称。"
                    endTime <= startTime -> error = "结束时间必须晚于开始时间。"
                    else -> onSave(cleanName, selectedDate, startTime, endTime, location, campus, remark)
                }
            }) { Text("保存") }
        },
    )
}

@Composable
private fun WheelSelectorCard(
    label: String,
    value: String,
    expanded: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (expanded) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun formatClock(time: LocalTime): String =
    String.format(Locale.US, "%02d:%02d", time.hour, time.minute)

internal fun adjustExamEndTime(newStart: LocalTime, currentEnd: LocalTime): LocalTime {
    if (currentEnd > newStart) return currentEnd
    val startMin = newStart.hour * 60 + newStart.minute
    val targetMin = (startMin + 120).coerceAtMost(23 * 60 + 59)
    return if (targetMin > startMin) LocalTime.of(targetMin / 60, targetMin % 60) else currentEnd
}

internal fun formatExamDuration(start: LocalTime, end: LocalTime): String? {
    val minutes = ChronoUnit.MINUTES.between(start, end)
    if (minutes <= 0) return null
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "时长：${h} 小时 ${m} 分钟"
        h > 0 -> "时长：${h} 小时"
        else -> "时长：${m} 分钟"
    }
}
