package com.zzupocket.app.ui.grades

import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.*
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.WhpuTermSelector
import com.zzupocket.app.ui.components.whpuQueryTermViewModel
import com.zzupocket.app.ui.login.WhpuAccountChangeDialog
import com.zzupocket.app.ui.widget.Widgets
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WhpuGradeScreen(onBack: () -> Unit, onLogin: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val termViewModel = whpuQueryTermViewModel(WhpuQuery.GRADES)
    val selection by termViewModel.state.collectAsStateWithLifecycle()
    val term = selection.term
    val repository = AppGraph.whpuGradeRepository
    val cacheFlow = remember(term) { repository.observe(term) }
    val cached by cacheFlow.collectAsStateWithLifecycle(initialValue = null)
    val allCacheFlow = remember { repository.observeAllCached() }
    val allCached by allCacheFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val snapshot = cached?.takeIf { it.term == term }

    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var accountChange by remember { mutableStateOf<WhpuAcademicException.AccountChangeRequired?>(null) }
    var gpaAllTerms by remember { mutableStateOf(false) }
    var gradeFilter by remember { mutableStateOf(GradeFilter.ALL) }
    var showExportDialog by remember { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(WhpuCalendar.zone) }

    val effectiveAllTerms = gpaAllTerms || (snapshot == null && allCached.isNotEmpty())
    val gpaSnapshots = remember(effectiveAllTerms, snapshot, allCached) {
        if (effectiveAllTerms) allCached else listOfNotNull(snapshot)
    }
    val gpaSummary = remember(gpaSnapshots, gradeFilter) {
        WhpuGradeGpaCalculator.calculate(gpaSnapshots, gradeFilter)
    }
    val visibleGrades = remember(snapshot, gradeFilter, selection.loaded) {
        if (!selection.loaded) emptyList()
        else snapshot?.grades.orEmpty().filter { WhpuGradeGpaCalculator.matchesFilter(it, gradeFilter) }
    }

    fun refresh(replace: Boolean = false, legacyAccount: WhpuAccountId? = null) {
        val selected = term
        AppGraph.whpuSessionManager.acceptBrowserSession(
            CookieManager.getInstance().getCookie(WhpuWebPolicy.SCHEDULE), WebSettings.getDefaultUserAgent(context),
            CookieManager.getInstance().getCookie(WhpuWebPolicy.GRADES),
            CookieManager.getInstance().getCookie(WhpuWebPolicy.EXAMS),
        )
        busy = true
        message = "正在读取完整学期成绩…"
        job = scope.launch {
            try {
                val result = repository.refresh(selected, replace, legacyAccount)
                job = null
                message = "已保存 ${result.grades.size} 条成绩，可离线查看。"
                runCatching { Widgets.refreshAll(context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuAcademicException.AccountChangeRequired) {
                accountChange = e
                message = "尚未替换本机数据。"
            } catch (e: Exception) {
                message = when (e) {
                    is WhpuAcademicException.SessionExpired -> "登录尚未完成或已过期，请点击“学校登录”。"
                    is WhpuAcademicException.MissingAccount -> "学校响应缺少账号信息，暂不能确认成绩归属。"
                    is WhpuAcademicException.SessionChanged -> "登录状态已变化，请重新刷新。"
                    is WhpuAcademicException.Forbidden -> "学校拒绝了查询请求，请稍后重试。"
                    is WhpuAcademicException.Network -> "网络连接失败，请检查网络后重试。"
                    is WhpuAcademicException.Http -> "学校服务暂不可用（${e.code}）。"
                    is WhpuAcademicException.Parse, is IllegalArgumentException -> "成绩响应不完整或格式暂不支持，请稍后重试。"
                    else -> "成绩保存失败，请重试。"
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

    if (showExportDialog) {
        GradeExportDialog(
            currentSnapshot = snapshot,
            allSnapshots = allCached,
            initialAllTerms = effectiveAllTerms,
            initialFilter = gradeFilter,
            onDismiss = { showExportDialog = false },
        )
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("成绩查询") },
            navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
            actions = {
                TextButton(
                    enabled = !busy && allCached.isNotEmpty(),
                    onClick = { showExportDialog = true },
                ) { Text("导出总汇") }
            },
        )
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                WhpuTermSelector(term, enabled = !busy && selection.enabled, onSelect = termViewModel::select)
                selection.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    if (!selection.loaded) TextButton(onClick = termViewModel::load) { Text("重试") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { refresh() }, enabled = !busy && selection.enabled) {
                        Text(if (busy) "刷新中…" else "刷新成绩")
                    }
                    TextButton(onClick = onLogin, enabled = !busy && selection.enabled) { Text("学校登录 / 换账号") }
                    if (job?.isActive == true) TextButton(onClick = {
                        job?.cancel(); message = "已取消刷新，原缓存保留。"
                    }) { Text("取消刷新") }
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
            }

            if (selection.loaded && allCached.isNotEmpty()) {
                item {
                    GpaSummaryCard(
                        summary = gpaSummary,
                        allTermsSelected = effectiveAllTerms,
                        hasCurrentSnapshot = snapshot != null,
                        cachedTermCount = allCached.size,
                        filter = gradeFilter,
                        onSelectScope = { gpaAllTerms = it },
                        onSelectFilter = { gradeFilter = it },
                        onOpenExport = { showExportDialog = true },
                    )
                }
            }

            item {
                if (!selection.loaded) {
                    Text("正在恢复学期选择…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (snapshot == null) {
                    Text("本学期尚无成绩缓存。登录学校后点击刷新。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val countText = if (gradeFilter == GradeFilter.ALL) {
                        "学校成绩 · 本地缓存 · ${snapshot.grades.size} 条"
                    } else {
                        "学校成绩 · ${gradeFilter.label} · ${visibleGrades.size}/${snapshot.grades.size} 条"
                    }
                    Text(countText, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "更新于 ${dateFormat.format(Instant.ofEpochMilli(snapshot.fetchedAt))}（北京时间）",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (snapshot.grades.isEmpty()) {
                        Text("学校本次查询返回本学期暂无成绩。", modifier = Modifier.padding(top = 12.dp))
                    } else if (visibleGrades.isEmpty()) {
                        Text("当前筛选口径下暂无课程，可切换上方筛选查看全部。", modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }

            items(visibleGrades) { grade ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(grade.courseName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            grade.grade ?: "未公布",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text("学分：${grade.credits ?: "—"}    成绩性质：${grade.examType ?: "未提供"}")
                        Text("绩点：${grade.gradePoint ?: "—"}    学分绩点：${grade.creditGradePoint ?: "—"}")
                        grade.courseNature?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        grade.courseCode?.let { Text("课程代码：$it", style = MaterialTheme.typography.bodySmall) }
                        grade.assessment?.let { Text("考核方式：$it", style = MaterialTheme.typography.bodySmall) }
                        grade.remark?.let { Text("成绩备注：$it") }
                        grade.voided?.takeIf { it != "否" }?.let { Text("成绩作废：$it") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GpaSummaryCard(
    summary: GradeGpaSummary,
    allTermsSelected: Boolean,
    hasCurrentSnapshot: Boolean,
    cachedTermCount: Int,
    filter: GradeFilter,
    onSelectScope: (Boolean) -> Unit,
    onSelectFilter: (GradeFilter) -> Unit,
    onOpenExport: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "平均学分绩点与总汇",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenExport) { Text("导出") }
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !allTermsSelected,
                    enabled = hasCurrentSnapshot,
                    onClick = { onSelectScope(false) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("当前学期") }
                SegmentedButton(
                    selected = allTermsSelected,
                    onClick = { onSelectScope(true) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("全部已缓存 ($cachedTermCount)") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                GpaMetricItem(
                    label = "平均学分绩点",
                    value = WhpuGradeGpaCalculator.formatGpa(summary.gpa, 2),
                    sub = summary.gpa?.let { "精确 ${WhpuGradeGpaCalculator.formatGpa(it, 4)}" } ?: "暂无数据",
                    highlight = true,
                    modifier = Modifier.weight(1f),
                )
                GpaMetricItem(
                    label = "加权平均分",
                    value = WhpuGradeGpaCalculator.formatScore(summary.weightedAverageScore),
                    sub = "按学分加权",
                    modifier = Modifier.weight(1f),
                )
                GpaMetricItem(
                    label = "已计学分",
                    value = WhpuGradeGpaCalculator.formatCredits(summary.totalCredits),
                    sub = "计入 ${summary.countedCourseCount} 门",
                    modifier = Modifier.weight(1f),
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GradeFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { onSelectFilter(item) },
                        label = { Text(item.label) },
                    )
                }
            }

            val notes = buildList {
                if (summary.passedCredits != summary.totalCredits) {
                    add("通过学分 ${WhpuGradeGpaCalculator.formatCredits(summary.passedCredits)}")
                }
                if (summary.failedCourseCount > 0) add("不及格 ${summary.failedCourseCount} 门")
                if (summary.skippedCourseCount > 0) add("跳过作废/无绩点 ${summary.skippedCourseCount} 门")
            }
            if (notes.isNotEmpty()) {
                Text(
                    text = notes.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (allTermsSelected && summary.terms.size > 1) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "各学期绩点明细",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    summary.terms.forEach { term ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = term.termLabel,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "GPA ${WhpuGradeGpaCalculator.formatGpa(term.gpa, 2)} · " +
                                    "加权 ${WhpuGradeGpaCalculator.formatScore(term.weightedAverageScore)} · " +
                                    "${WhpuGradeGpaCalculator.formatCredits(term.totalCredits)}学分",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Text(
                text = "优先采用教务下发学分绩点（Σ学分×绩点 ÷ Σ学分）计算，统计结果仅供参考。切换到其他学期刷新一次即可纳入「全部已缓存」总汇。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GpaMetricItem(
    label: String,
    value: String,
    sub: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall)
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
