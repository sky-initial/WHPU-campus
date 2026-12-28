package com.zzupocket.app.ui.grades

import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.prefs.UiPrefs
import com.zzupocket.app.data.whpu.GradeFilter
import com.zzupocket.app.data.whpu.GradeGpaSummary
import com.zzupocket.app.data.whpu.GradeRowDedupRole
import com.zzupocket.app.data.whpu.ResolvedGradeRow
import com.zzupocket.app.data.whpu.ResolvedMaxGpa
import com.zzupocket.app.data.whpu.WhpuAcademicException
import com.zzupocket.app.data.whpu.WhpuAccountId
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.WhpuGradeGpaCalculator
import com.zzupocket.app.data.whpu.WhpuQuery
import com.zzupocket.app.data.whpu.WhpuWebPolicy
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.EmptyStateCard
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.InlineMessageBanner
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.SharedKeys
import com.zzupocket.app.ui.components.WhpuTermSelector
import com.zzupocket.app.ui.components.sharedBoundsIfAvailable
import com.zzupocket.app.ui.components.whpuQueryTermViewModel
import com.zzupocket.app.ui.login.WhpuAccountChangeDialog
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.tabular
import com.zzupocket.app.ui.widget.Widgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter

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
    val uiPrefsFlow = remember { AppGraph.uiPrefsStore.flow }
    val uiPrefs by uiPrefsFlow.collectAsStateWithLifecycle(initialValue = UiPrefs())
    val snapshot = cached?.takeIf { it.term == term }

    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var accountChange by remember { mutableStateOf<WhpuAcademicException.AccountChangeRequired?>(null) }
    var gpaAllTerms by remember { mutableStateOf(false) }
    var gradeFilter by remember { mutableStateOf(GradeFilter.ALL) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showMaxGpaDialog by remember { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(WhpuCalendar.zone) }

    val nonEmptyCachedCount = remember(allCached) { allCached.count { it.grades.isNotEmpty() } }
    val effectiveAllTerms = gpaAllTerms || (snapshot == null && nonEmptyCachedCount > 0)
    val allTermsSummary = remember(allCached, gradeFilter) {
        WhpuGradeGpaCalculator.calculate(allCached, gradeFilter)
    }
    val currentTermSummary = remember(snapshot, allCached, gradeFilter) {
        WhpuGradeGpaCalculator.calculateForTerm(snapshot, allCached, gradeFilter)
    }
    val gpaSummary = if (effectiveAllTerms) allTermsSummary else currentTermSummary
    val autoMaxGpa = remember(allCached) { WhpuGradeGpaCalculator.inferMaxGpa(allCached) }
    val resolvedMaxGpa = remember(allCached, uiPrefs.gpaScaleOverride) {
        WhpuGradeGpaCalculator.resolveMaxGpa(allCached, uiPrefs.gpaScaleOverride?.toDouble())
    }
    val visibleRows = remember(currentTermSummary, selection.loaded) {
        if (!selection.loaded) emptyList()
        else currentTermSummary.terms.firstOrNull()?.rows.orEmpty()
    }

    fun refresh(replace: Boolean = false, legacyAccount: WhpuAccountId? = null) {
        val selected = term
        AppGraph.whpuSessionManager.acceptBrowserSession(
            CookieManager.getInstance().getCookie(WhpuWebPolicy.SCHEDULE),
            WebSettings.getDefaultUserAgent(context),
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

    if (showExportDialog) {
        GradeExportDialog(
            currentSnapshot = snapshot,
            allSnapshots = allCached,
            initialAllTerms = effectiveAllTerms,
            initialFilter = gradeFilter,
            onDismiss = { showExportDialog = false },
        )
    }

    if (showMaxGpaDialog) {
        MaxGpaScaleDialog(
            resolved = resolvedMaxGpa,
            inferredAuto = autoMaxGpa,
            onDismiss = { showMaxGpaDialog = false },
            onSave = { value ->
                showMaxGpaDialog = false
                scope.launch { AppGraph.uiPrefsStore.setGpaScaleOverride(value) }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = "成绩查询",
                onBack = onBack,
                centered = true,
                actions = {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    IconButton(
                        enabled = !busy && nonEmptyCachedCount > 0,
                        onClick = { showExportDialog = true },
                    ) {
                        Icon(Icons.Rounded.IosShare, contentDescription = "导出总汇")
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
            val showGpaHero = selection.loaded && allCached.isNotEmpty()
            if (showGpaHero) {
                item(key = "gpa_summary") {
                    GpaSummaryCard(
                        summary = gpaSummary,
                        resolvedMaxGpa = resolvedMaxGpa,
                        allTermsSelected = effectiveAllTerms,
                        hasCurrentSnapshot = snapshot != null,
                        cachedTermCount = nonEmptyCachedCount,
                        filter = gradeFilter,
                        onSelectScope = { gpaAllTerms = it },
                        onSelectFilter = { gradeFilter = it },
                        onOpenMaxGpa = { showMaxGpaDialog = true },
                        onOpenExport = { showExportDialog = true },
                        modifier = Modifier.sharedBoundsIfAvailable(SharedKeys.GRADES),
                    )
                }
            }

            item(key = "term_controls") {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (!showGpaHero) Modifier.sharedBoundsIfAvailable(SharedKeys.GRADES) else Modifier),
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
                                Text(if (busy) "刷新中…" else "刷新成绩")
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

            item(key = "list_status") {
                if (!selection.loaded) {
                    Text("正在恢复学期选择…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (snapshot == null) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Assessment,
                        title = "本学期尚无成绩缓存",
                        description = "登录学校后点击「刷新成绩」，支持离线查看与 GPA 自动统计。",
                    )
                } else {
                    val countText = if (gradeFilter == GradeFilter.ALL) {
                        "本学期成绩 · ${snapshot.grades.size} 条"
                    } else {
                        "本学期成绩 · ${gradeFilter.label} · ${visibleRows.size}/${snapshot.grades.size} 条"
                    }
                    SectionHeader(
                        title = countText,
                        trailing = {
                            Text(
                                text = dateFormat.format(Instant.ofEpochMilli(snapshot.fetchedAt)),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                    if (snapshot.grades.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Assessment,
                            title = "本学期暂无成绩",
                            description = "学校本次查询返回本学期还没有已公布的课程成绩。",
                        )
                    } else if (visibleRows.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Assessment,
                            title = "该筛选口径下暂无课程",
                            description = "可切换上方筛选标签查看全部课程。",
                        )
                    }
                }
            }

            itemsIndexed(
                items = visibleRows,
                key = { idx, row -> "${row.grade.courseCode ?: row.grade.courseName}:${row.grade.examType.orEmpty()}:$idx" },
            ) { _, row ->
                GradeCourseCard(row = row)
            }
        }
    }
}

@Composable
private fun GradeCourseCard(row: ResolvedGradeRow) {
    val grade = row.grade
    val dark = LocalIsDarkTheme.current
    val scoreText = grade.grade ?: "未公布"
    val numericScore = row.numericScore
    val failed = row.isFailed
    val excellent = remember(numericScore, scoreText) {
        (numericScore != null && numericScore >= 90.0) || scoreText.contains("优")
    }
    val statusTag = remember(row) { row.statusBadgeLabel() }
    val badgeBg = when {
        failed -> MaterialTheme.colorScheme.errorContainer.copy(alpha = if (dark) 0.55f else 0.85f)
        excellent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (dark) 0.55f else 0.85f)
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (dark) 0.45f else 0.7f)
    }
    val badgeFg = when {
        failed -> MaterialTheme.colorScheme.onErrorContainer
        excellent -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val tagBg = when {
        row.passedByLaterAttempt -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (dark) 0.55f else 0.85f)
        row.dedupRole == GradeRowDedupRole.SAME_TERM_REPEAT_OVERALL_BEST ||
            row.dedupRole == GradeRowDedupRole.LATER_TERM_REPEAT_OVERALL_BEST ->
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (dark) 0.5f else 0.8f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (dark) 0.6f else 0.9f)
    }
    val tagFg = when {
        row.passedByLaterAttempt -> MaterialTheme.colorScheme.onPrimaryContainer
        row.dedupRole == GradeRowDedupRole.SAME_TERM_REPEAT_OVERALL_BEST ||
            row.dedupRole == GradeRowDedupRole.LATER_TERM_REPEAT_OVERALL_BEST ->
            MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = grade.courseName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                statusTag?.let { label ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = tagBg,
                        contentColor = tagFg,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                val primaryMeta = buildList {
                    grade.credits?.let { add("${it} 学分") }
                    grade.courseNature?.takeIf { it.isNotBlank() }?.let { add(it) }
                    grade.examType?.takeIf { it.isNotBlank() && it != "正常考试" }?.let { add(it) }
                }.joinToString(" · ")
                if (primaryMeta.isNotEmpty()) {
                    Text(
                        text = primaryMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val extraMeta = buildList {
                    grade.creditGradePoint?.let { add("学分绩点 $it") }
                    grade.assessment?.takeIf { it.isNotBlank() }?.let { add(it) }
                    grade.courseCode?.takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString(" · ")
                if (extraMeta.isNotEmpty()) {
                    Text(
                        text = extraMeta,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
                grade.remark?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = "备注：$it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                grade.voided?.takeIf { it != "否" }?.let {
                    Text(
                        text = "成绩作废：$it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeBg,
                    contentColor = badgeFg,
                ) {
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                grade.gradePoint?.let { gp ->
                    Text(
                        text = "绩点 $gp",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GpaSummaryCard(
    summary: GradeGpaSummary,
    resolvedMaxGpa: ResolvedMaxGpa,
    allTermsSelected: Boolean,
    hasCurrentSnapshot: Boolean,
    cachedTermCount: Int,
    filter: GradeFilter,
    onSelectScope: (Boolean) -> Unit,
    onSelectFilter: (GradeFilter) -> Unit,
    onOpenMaxGpa: () -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalIsDarkTheme.current
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = if (dark) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
        },
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                TextButton(enabled = cachedTermCount > 0, onClick = onOpenExport) { Text("导出总汇") }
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
                    enabled = cachedTermCount > 0 || allTermsSelected,
                    onClick = { onSelectScope(true) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("全部已缓存 ($cachedTermCount)") }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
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

            // 简洁进度分布条（按当前满绩点上限展示 GPA 占比，可点击纠错满绩点）
            val maxGpa = resolvedMaxGpa.maxGpa
            val gpaRatio = ((summary.gpa ?: 0.0) / maxGpa).toFloat().coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (summary.countedCourseCount > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(gpaRatio.coerceAtLeast(0.06f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val scaleSource = when {
                        resolvedMaxGpa.isCustom -> "手动纠错"
                        resolvedMaxGpa.inferredFromGrades -> "教务自动匹配"
                        else -> "默认制式"
                    }
                    Text(
                        text = "满绩点标尺 ${WhpuGradeGpaCalculator.formatMaxGpa(maxGpa)} · $scaleSource",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = if (dark) 0.45f else 0.78f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenMaxGpa),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "满绩纠错",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                if (summary.passedLaterCourseCount > 0) add("其中 ${summary.passedLaterCourseCount} 门后续已通过")
                if (summary.deduplicatedRecordCount > 0) add("已去重 ${summary.deduplicatedRecordCount} 条补考/重修记录")
                if (summary.skippedCourseCount > 0) add("跳过作废/未出分 ${summary.skippedCourseCount} 门")
            }
            if (notes.isNotEmpty()) {
                Text(
                    text = notes.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (allTermsSelected && summary.terms.size > 1) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Text(
                text = "同课程自动去重（总汇按最高有效成绩计 1 次，分学期按首修计入），未出分空学期不参与汇总；仅供参考。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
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
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.displaySmall.tabular() else MaterialTheme.typography.headlineMedium.tabular(),
            fontWeight = FontWeight.Bold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaxGpaScaleDialog(
    resolved: ResolvedMaxGpa,
    inferredAuto: Double?,
    onDismiss: () -> Unit,
    onSave: (Float?) -> Unit,
) {
    val autoDisplay = WhpuGradeGpaCalculator.formatMaxGpa(inferredAuto ?: WhpuGradeGpaCalculator.DEFAULT_MAX_GPA)
    var useAuto by remember(resolved) { mutableStateOf(!resolved.isCustom) }
    var customText by remember(resolved) {
        mutableStateOf(
            if (resolved.isCustom) WhpuGradeGpaCalculator.formatMaxGpa(resolved.maxGpa)
            else autoDisplay,
        )
    }
    val parsed = customText.trim().toDoubleOrNull()
    val validCustom = parsed != null &&
        parsed.isFinite() &&
        parsed in WhpuGradeGpaCalculator.MIN_MAX_GPA..WhpuGradeGpaCalculator.MAX_MAX_GPA
    val presets = listOf(5.0, 4.5, 4.0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("满绩点标尺设置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "平均学分绩点严格按教务下发绩点计算；满绩点仅用于「校园」仪表台和本页的进度标尺上限，若与学院实际制式不符可在此纠错。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = useAuto,
                        onClick = {
                            useAuto = true
                            customText = autoDisplay
                        },
                        label = {
                            Text(
                                if (inferredAuto != null) "自动匹配 ($autoDisplay)"
                                else "自动默认 ($autoDisplay)",
                            )
                        },
                    )
                    presets.forEach { preset ->
                        val label = WhpuGradeGpaCalculator.formatMaxGpa(preset)
                        FilterChip(
                            selected = !useAuto && parsed != null && kotlin.math.abs(parsed - preset) < 1e-4,
                            onClick = {
                                useAuto = false
                                customText = label
                            },
                            label = { Text("$label 制") },
                        )
                    }
                }
                OutlinedTextField(
                    value = customText,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it.isDigit() || it == '.' }.take(5)
                        useAuto = false
                        customText = filtered
                    },
                    label = { Text("自定义满绩点（1.0 - 10.0）") },
                    placeholder = { Text("例如 5.0") },
                    singleLine = true,
                    isError = !useAuto && !validCustom,
                    supportingText = {
                        if (!useAuto && !validCustom) {
                            Text("请输入 1.0 到 10.0 之间的数字")
                        } else if (useAuto) {
                            Text(
                                if (inferredAuto != null) "当前已根据教务成绩自动识别为 $autoDisplay 满绩制"
                                else "尚未检测到足够百分制样本，默认采用 5.0 满绩制",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = useAuto || validCustom,
                onClick = {
                    if (useAuto) onSave(null)
                    else onSave(parsed!!.toFloat())
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
