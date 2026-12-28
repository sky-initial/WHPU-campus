package com.zzupocket.app.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import com.zzupocket.app.ui.components.GlassCard
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.core.ScheduleText
import com.zzupocket.app.core.WeekMath
import com.zzupocket.app.data.gms.GmsScheduleSource
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.BlockBorder
import com.zzupocket.app.data.prefs.CourseColorMode
import com.zzupocket.app.data.prefs.CoursePalettePreset
import com.zzupocket.app.data.prefs.CourseTextMode
import com.zzupocket.app.data.prefs.GridDensity
import com.zzupocket.app.data.prefs.UiPrefs
import com.zzupocket.app.ui.components.AmbientAtmosphereLayer
import com.zzupocket.app.ui.components.bouncyClickable
import com.zzupocket.app.ui.nav.DOCK_CLEARANCE
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import androidx.compose.ui.draw.clip
import com.zzupocket.app.data.repo.ScheduleRepository
import com.zzupocket.app.data.whpu.CourseReschedule
import com.zzupocket.app.data.whpu.CourseRescheduleEngine
import com.zzupocket.app.domain.Course
import com.zzupocket.app.domain.FocusRecord
import com.zzupocket.app.domain.FocusStats
import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Phase
import com.zzupocket.app.domain.Semester
import com.zzupocket.app.domain.Session
import com.zzupocket.app.domain.toSlotLines
import com.zzupocket.app.domain.currentTeachers
import com.zzupocket.app.domain.teachingSessions
import com.zzupocket.app.ui.components.CollapsibleSection
import com.zzupocket.app.ui.components.WeekStartWheelDialog
import java.time.LocalDate
import java.time.LocalTime

private val CELL_HEIGHT = 54.dp
private val UNIT_COL_WIDTH = 44.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    onOpenLogin: () -> Unit,
    onOpenOverview: (Int) -> Unit,
    onOpenDisplaySettings: () -> Unit,
    vm: ScheduleViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val prefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = UiPrefs())
    var showSemesters by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var dayFlowMode by rememberSaveable { mutableStateOf(false) }
    var rescheduleTarget by remember { mutableStateOf<Session?>(null) }

    var today by remember { mutableStateOf(com.zzupocket.app.data.whpu.WhpuCalendar.today()) }
    LaunchedEffect(Unit) {
        while (true) {
            today = com.zzupocket.app.data.whpu.WhpuCalendar.today()
            kotlinx.coroutines.delay(60_000)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        today = com.zzupocket.app.data.whpu.WhpuCalendar.today()
        vm.onResume()
    }
    val visibleWeeks = if (state.gradMode) state.gmsWeeks else state.weeks
    val displayedWeek = if (state.gradMode) state.gmsWeekIndex else state.weekIndex
    val actualWeek = state.weekStart?.takeIf { state.weekConfirmed }
        ?.let { WeekMath.weekIndexAt(it, today) }?.takeIf { it in visibleWeeks }
    val hasWallpaper = prefs.backgroundPath != null
    val headerShadow = wallpaperShadow(hasWallpaper, MaterialTheme.colorScheme.surface)

    if (!state.loading && state.selectedSemester?.id?.let {
            com.zzupocket.app.data.whpu.WhpuTerm.fromSemesterId(it) != null
        } == true && state.weekStart == null) {
        WeekStartWheelDialog(
            initialDate = com.zzupocket.app.data.whpu.WhpuCalendar.today(),
            requiredDay = java.time.DayOfWeek.of(state.weekStartDay.isoDay),
            onConfirm = vm::setWeekStartDate,
        )
    }

    if (showExportDialog) {
        ScheduleExportDialog(onDismiss = { showExportDialog = false })
    }

    Box(Modifier.fillMaxSize()) {
        if (!hasWallpaper) {
            AmbientAtmosphereLayer()
        }
        Column(Modifier.fillMaxSize()) {
            ScheduleReferenceHeader(
                week = displayedWeek.takeIf { visibleWeeks.isNotEmpty() },
                today = today,
                isActualWeek = actualWeek == null || displayedWeek == actualWeek,
                semesterName = if (state.gradMode) state.gmsSemester?.displayName ?: "研究生课表" else state.selectedSemester?.displayName,
                gradMode = state.gradMode,
                hasReschedules = state.reschedules.isNotEmpty(),
                dayFlowMode = dayFlowMode,
                labelShadow = headerShadow,
                onPickWeek = { if (visibleWeeks.isNotEmpty()) showWeekPicker = true },
                onAddPlan = { vm.openPlanEditor() },
                onSync = {
                    if (state.gradMode) vm.loadGmsWeek(force = true)
                    else if (state.selectedSemester?.id?.let { com.zzupocket.app.data.whpu.WhpuTerm.fromSemesterId(it) } != null) onOpenLogin()
                    else vm.refresh()
                },
                onExport = { showExportDialog = true },
                onOpenReschedule = { vm.openRescheduleManager() },
                onToggleDayFlow = { dayFlowMode = !dayFlowMode },
                onPickSemester = { showSemesters = true },
                onOpenDisplaySettings = onOpenDisplaySettings,
            )

            if (!state.weekConfirmed && visibleWeeks.isNotEmpty()) {
                Text(
                    text = "周次为自动推断，点此在课表设置中确认第一周日期",
                    style = MaterialTheme.typography.labelSmall.copy(shadow = headerShadow),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenDisplaySettings)
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }

            if (state.selectedSemester?.id == com.zzupocket.app.data.whpu.WhpuScheduleMapper.DEMO_SEMESTER_ID) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "演示课表 · 课程与作息均为示例",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenLogin) { Text("导入真实课表") }
                }
            }
            if (state.practiceCourses.isNotEmpty()) {
                var practiceExpanded by rememberSaveable(state.selectedSemester?.id) { mutableStateOf(false) }
                CollapsibleSection("实践安排 · ${state.practiceCourses.size} 项", practiceExpanded, { practiceExpanded = it }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                        state.practiceCourses.forEach { practice ->
                            val weeks = practice.weeks.sorted().joinToString("、")
                            Text(
                                text = listOfNotNull(
                                    "实践安排：${practice.name ?: "未命名"}",
                                    weeks.takeIf { it.isNotEmpty() }?.let { "第${it}周" },
                                    practice.teacher?.takeIf { it.isNotBlank() },
                                    practice.campus?.takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            state.error?.takeIf { !state.gradMode }?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            state.cacheNotice?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (state.cacheNoticeNeedsLogin) {
                                vm.openGmsLogin()
                            } else if (state.gradMode) {
                                vm.loadGmsWeek(force = true)
                            } else {
                                vm.refresh()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            state.notice?.let { msg ->
                Text(
                    text = "$msg（点一下收起）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.dismissNotice() }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            state.planNotice?.let { msg ->
                Text(
                    text = "$msg（点一下收起）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.clearPlanNotice() }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.gradMode && state.gmsSessions.isNotEmpty() -> {
                        WeekPager(
                            weeks = state.gmsWeeks,
                            weekIndex = state.gmsWeekIndex,
                            sessionsOf = state::gmsSessionsOf,
                            periods = state.gmsPeriods,
                            weekMondayOf = { week ->
                                state.weekStart
                                    ?.let { WeekMath.dateOf(it, week, 1, state.weekStartDay) }
                                    ?: ScheduleText.mondayOf(state.gmsSemester?.startDate, week)
                            },
                            onWeekSelected = vm::goToGmsWeek,
                            prefs = prefs,
                            dayFlowMode = dayFlowMode,
                            today = today,
                            onSessionClick = vm::onSessionClick,
                        )
                    }

                    state.gradMode || state.weeks.isEmpty() -> NoSemesterBlock(
                        loggedIn = state.loggedIn,
                        loading = state.loading,
                        gradMode = state.gradMode,
                        gmsLessons = state.gmsLessons,
                        gmsBusy = state.gmsBusy,
                        gmsError = state.gmsError,
                        gmsDialogOpen = state.gmsDialogOpen,
                        onLogin = onOpenLogin,
                        onRefresh = vm::refresh,
                        onGmsLogin = vm::openGmsLogin,
                        onGmsRefresh = { vm.loadGmsWeek(force = true) },
                        onGmsDialogDismiss = vm::closeGmsLogin,
                        onGmsAdopt = vm::adoptGmsSession,
                        onGradFallback = vm::useGradSchedule,
                    )

                    else -> {
                        val weekReady = state.weekResolvedOn != null || !state.loading
                        if (weekReady) {
                            WeekPager(
                                weeks = state.weeks,
                                weekIndex = state.weekIndex,
                                sessionsOf = state::sessionsOf,
                                periods = state.periods,
                                weekMondayOf = { week ->
                                    state.weekStart
                                        ?.let { WeekMath.dateOf(it, week, 1, state.weekStartDay) }
                                        ?: ScheduleText.mondayOf(state.selectedSemester?.startDate, week)
                                },
                                onWeekSelected = vm::goToWeek,
                                prefs = prefs,
                                dayFlowMode = dayFlowMode,
                                today = today,
                                onSessionClick = vm::onSessionClick,
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }

                // 滑离本周时右侧边缘滑出「回到本周」耳标
                BackToCurrentWeekTab(
                    visible = actualWeek != null && displayedWeek != actualWeek && visibleWeeks.isNotEmpty(),
                    onClick = {
                        actualWeek?.let { target ->
                            if (state.gradMode) vm.goToGmsWeek(target) else vm.goToWeek(target)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(bottom = DOCK_CLEARANCE / 2),
                )
            }
        }
    }

    if (showSemesters) {
        SemesterSheet(
            semesters = state.semesters,
            selectedId = state.selectedSemester?.id,
            onPick = { vm.selectSemester(it); showSemesters = false },
            onDismiss = { showSemesters = false },
        )
    }

    if (showWeekPicker) {
        WeekPickerDialog(
            weeks = if (state.gradMode) state.gmsWeeks else state.weeks,
            current = if (state.gradMode) state.gmsWeekIndex else state.weekIndex,
            actualWeek = actualWeek,
            onPick = {
                if (state.gradMode) vm.goToGmsWeek(it) else vm.goToWeek(it)
                showWeekPicker = false
            },
            onDismiss = { showWeekPicker = false },
        )
    }

    state.detailCourse?.let { course ->
        CourseDetailSheet(
            course = course,
            weekIndex = if (state.gradMode) state.gmsWeekIndex else state.weekIndex,
            selectedSession = state.detailSession,
            palettePreset = prefs.coursePalettePreset,
            onDismiss = vm::closeDetail,
            overrides = state.detailOverrides,
            onApplyEdits = vm::applyDisplayEdits,
            onApplyAppearance = vm::applyCourseAppearance,
            onResetOverrides = vm::resetDisplayOverrides,
            activeReschedule = state.detailReschedule,
            onOpenReschedule = if (!state.gradMode) { s -> rescheduleTarget = s } else null,
            onRevertReschedule = if (!state.gradMode) vm::revertReschedule else null,
        )
    }

    rescheduleTarget?.let { target ->
        CourseRescheduleDialog(
            session = target,
            existingReschedule = CourseRescheduleEngine.findForSession(state.reschedules, target),
            allSessions = state.allSessions,
            availableWeeks = state.weeks.ifEmpty { (1..20).toList() },
            periods = state.periods,
            onDismiss = { rescheduleTarget = null },
            onSave = { cancelled, week, weekday, startUnit, endUnit, room, note ->
                rescheduleTarget = null
                vm.saveSessionReschedule(
                    session = target,
                    cancelled = cancelled,
                    newWeekIndex = week,
                    newWeekday = weekday,
                    newStartUnit = startUnit,
                    newEndUnit = endUnit,
                    newRoom = room,
                    note = note,
                )
            },
            onRevert = { id ->
                rescheduleTarget = null
                vm.revertReschedule(id)
            },
        )
    }

    if (state.rescheduleManagerOpen) {
        RescheduleManagerDialog(
            reschedules = state.reschedules,
            allSessions = state.allSessions,
            availableWeeks = state.weeks.ifEmpty { (1..20).toList() },
            currentWeek = state.weekIndex,
            onDismiss = vm::closeRescheduleManager,
            onApplyWholeDay = vm::applyWholeDayReschedule,
            onRevertOne = vm::revertReschedule,
            onRevertBatch = vm::revertRescheduleBatch,
            onClearAll = vm::clearAllReschedules,
        )
    }

    state.detailExam?.let { exam ->
        ExamBlockDetailSheet(
            exam = exam,
            onDismiss = vm::closeExamDetail,
            onDeleteManual = if (exam.isManual) vm::deleteManualExamFromSchedule else null,
        )
    }

    if (state.planEditorOpen) {
        PlanEditDialog(
            initial = state.editingPlan,
            semesterId = state.selectedSemester?.id ?: 0,
            availableWeeks = state.weeks.ifEmpty { (1..18).toList() },
            maxUnit = state.periods.size.coerceAtLeast(10),
            canStartFocus = true,
            currentWeek = state.weekIndex,
            onDismiss = vm::closePlanEditor,
            onSave = vm::savePlan,
            onDelete = { plan -> vm.deletePlan(plan.code) },
            onStartFocus = { plan ->
                vm.closePlanEditor()
                startFocusFor(name = plan.name, contextRef = "plan:${plan.code}")
            },
        )
    }

    if (state.pendingPlan != null) {
        PlanConflictDialog(
            conflicts = state.pendingConflicts,
            onConfirm = vm::confirmPendingPlan,
            onDismiss = vm::dismissPendingPlan,
        )
    }
}

/**
 * 从课表跳到番茄钟：标签自动用课名/日程名，并记下关联对象。
 * 这样统计里能算出"这门课实际专注了多久"。
 */
private fun startFocusFor(name: String, contextRef: String) {
    AppGraph.pomodoroEngine.start(
        phase = Phase.FOCUS,
        tagId = null,
        tagName = name,
        contextRef = contextRef,
    )
}

@Composable
private fun SemesterButton(semester: Semester?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    ) {
        Text(
            text = semester?.displayName ?: "选择学期",
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Filled.ArrowDropDown, contentDescription = "切换学期")
    }
}

@Composable
private fun WeekHeader(
    week: Int,
    isActualWeek: Boolean,
    total: Int,
    onPick: () -> Unit,
    onWallpaper: Boolean = false,
    /** 周次参数是否已确认；false 时表头下面给一行小灰字提醒（不抢眼，但看得见） */
    confirmed: Boolean = true,
    onOpenSettings: (() -> Unit)? = null,
) {
    val shadow = wallpaperShadow(onWallpaper, MaterialTheme.colorScheme.surface)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable(onClick = onPick),
            ) {
                // 只留周次。原来下面还有一行「9/21 - 9/27」的日期区间，用户要求删掉 ——
                // "这是哪几天"改由星期表头下面那行日期回答（每一列都有，翻到哪一周都看得出来）。
                // 也刻意不再显示「9/7 起」：用户觉得表头上挂基准日太啰嗦，基准改到设置页里看。
                Text(
                    text = (if (isActualWeek) "本周 · " else "") + "第 $week 周 / 共 $total 周",
                    style = MaterialTheme.typography.titleMedium.copy(shadow = shadow),
                    fontWeight = if (isActualWeek) FontWeight.Bold else FontWeight.Medium,
                    color = if (isActualWeek) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        if (!confirmed && onOpenSettings != null) {
            // 只在"周次是自动猜的、还没确认"时出现，确认后永久消失。
            // 用一行小灰字而不是按钮：它是个提醒，不该抢周次的视觉重量。
            Text(
                text = "周次为自动推断，可在课程表设置里确认",
                style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** 壁纸开着时给直接压在照片上的字加一层极轻投影 —— 比给文字垫实色块自然得多 */
private fun wallpaperShadow(enabled: Boolean, surface: Color): Shadow? = if (enabled) {
    Shadow(
        color = surface.copy(alpha = 0.7f),
        offset = Offset(0f, 1.5f),
        blurRadius = 4f,
    )
} else {
    null
}

private val WEEKDAY_HEADER_HEIGHT = 44.dp

@Composable
private fun WeekPager(
    weeks: List<Int>,
    weekIndex: Int,
    sessionsOf: (Int) -> List<Session>,
    periods: List<Period>,
    weekMondayOf: (Int) -> LocalDate?,
    onWeekSelected: (Int) -> Unit,
    prefs: UiPrefs,
    dayFlowMode: Boolean,
    today: LocalDate,
    onSessionClick: (Session) -> Unit,
) {
    val initial = weeks.indexOf(weekIndex).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initial, pageCount = { weeks.size })

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
            .collect { (page, scrolling) ->
                if (scrolling) return@collect
                weeks.getOrNull(page)?.let { if (it != weekIndex) onWeekSelected(it) }
            }
    }
    LaunchedEffect(weekIndex, weeks) {
        val idx = weeks.indexOf(weekIndex)
        if (idx >= 0 && idx != pagerState.currentPage) pagerState.animateScrollToPage(idx)
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val week = weeks.getOrNull(page)
        if (week != null) {
            val weekSessions = remember(week, sessionsOf) { sessionsOf(week) }
            val monday = weekMondayOf(week)
            if (dayFlowMode) {
                ScheduleDayFlowView(
                    sessions = weekSessions,
                    periods = periods,
                    weekMonday = monday,
                    today = today,
                    dayCount = prefs.dayCount,
                    palettePreset = prefs.coursePalettePreset,
                    onSessionClick = onSessionClick,
                )
            } else {
                ScheduleGrid(
                    sessions = weekSessions,
                    periods = periods,
                    prefs = prefs,
                    weekMonday = monday,
                    today = today,
                    onSessionClick = onSessionClick,
                )
            }
        }
    }
}

@Composable
private fun ScheduleGrid(
    sessions: List<Session>,
    periods: List<Period>,
    prefs: UiPrefs,
    weekMonday: java.time.LocalDate?,
    today: LocalDate,
    onSessionClick: (Session) -> Unit,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val days = 1..prefs.dayCount
    val maxUnit = remember(periods, sessions) {
        maxOf(
            10,
            periods.maxOfOrNull { it.indexNo } ?: 10,
            sessions.maxOfOrNull { it.endUnit } ?: 10,
        ).coerceAtMost(12)
    }
    val cellH = prefs.cellHeightDp.dp
    val gap = 2.dp
    val todayIso = today.toString()
    val now = com.zzupocket.app.data.whpu.WhpuCalendar.now()
    val hasWallpaper = prefs.backgroundPath != null
    val labelShadow = wallpaperShadow(hasWallpaper, MaterialTheme.colorScheme.surface)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val sessionsByDay = remember(sessions) { sessions.groupBy { it.weekday } }
    val monthNumber = (weekMonday ?: today).monthValue

    Column(Modifier.fillMaxSize()) {
        // 星期日期吸顶条（左列月份 + 7 列星期与日期，今天高对比圆角徽章）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(WEEKDAY_HEADER_HEIGHT)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.width(UNIT_COL_WIDTH),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "$monthNumber",
                    style = MaterialTheme.typography.labelLarge.copy(shadow = labelShadow).tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "月",
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = labelColor,
                    style = LocalTextStyle.current.copy(shadow = labelShadow),
                )
            }
            for (d in days) {
                val date = weekMonday?.plusDays((d - 1).toLong())
                val isToday = date != null && date == today
                val badgeBg = when {
                    !isToday -> Color.Transparent
                    style == AppVisualStyle.TACTILE -> if (dark) TactileColors.AccentOrange else TactileColors.MatteObsidian
                    style == AppVisualStyle.FLUID -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                }
                val badgeFg = when {
                    !isToday -> labelColor
                    style == AppVisualStyle.TACTILE -> Color.White
                    style == AppVisualStyle.FLUID -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.background
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = ScheduleText.weekdayName(d).removePrefix("周"),
                        style = MaterialTheme.typography.labelSmall.copy(shadow = labelShadow),
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                        color = if (isToday) MaterialTheme.colorScheme.onSurface else labelColor,
                    )
                    Spacer(Modifier.height(2.dp))
                    if (date != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeBg)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = date.dayOfMonth.toString(),
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                color = badgeFg,
                                style = LocalTextStyle.current.copy(shadow = if (isToday) null else labelShadow).tabular(),
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            val gridAlpha = when (style) {
                AppVisualStyle.FLUID -> 0.16f
                AppVisualStyle.EDITORIAL -> 0.28f
                AppVisualStyle.TACTILE -> 0.34f
            }
            val gridLine = MaterialTheme.colorScheme.outlineVariant.copy(alpha = gridAlpha)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 4.dp)
                    .drawBehind {
                        val unitW = UNIT_COL_WIDTH.toPx()
                        val rowH = cellH.toPx()
                        val gapPx = gap.toPx()
                        val stroke = 0.65.dp.toPx()
                        val dash = PathEffect.dashPathEffect(floatArrayOf(3.5.dp.toPx(), 4.dp.toPx()))
                        for (i in 0 until maxUnit) {
                            val y = (rowH + gapPx) * i
                            drawLine(gridLine, Offset(unitW, y), Offset(size.width, y), stroke, pathEffect = dash)
                        }
                        drawLine(gridLine, Offset(unitW, size.height), Offset(size.width, size.height), stroke, pathEffect = dash)
                        val dayCount = days.count()
                        val dayW = (size.width - unitW) / dayCount
                        for (i in 0..dayCount) {
                            val x = unitW + dayW * i
                            drawLine(gridLine, Offset(x, 0f), Offset(x, size.height), stroke, pathEffect = dash)
                        }
                    },
            ) {
                // 左侧节次列：醒目节号 + 清晰叠排起止时间（08:00 / 08:45）
                Column(
                    modifier = Modifier.width(UNIT_COL_WIDTH),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    for (unit in 1..maxUnit) {
                        Column(
                            modifier = Modifier.fillMaxWidth().height(cellH),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = "$unit",
                                style = MaterialTheme.typography.titleSmall.copy(shadow = labelShadow).tabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            periods.firstOrNull { it.indexNo == unit }?.let {
                                Text(
                                    text = it.startText,
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = labelColor,
                                    style = LocalTextStyle.current.copy(shadow = labelShadow).tabular(),
                                )
                                Text(
                                    text = it.endText,
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = labelColor.copy(alpha = 0.78f),
                                    style = LocalTextStyle.current.copy(shadow = labelShadow).tabular(),
                                )
                            }
                        }
                    }
                }

                for (day in days) {
                    DayColumn(
                        modifier = Modifier.weight(1f),
                        daySessions = sessionsByDay[day].orEmpty(),
                        maxUnit = maxUnit,
                        periods = periods,
                        prefs = prefs,
                        cellH = cellH,
                        gap = gap,
                        dark = dark,
                        todayIso = todayIso,
                        now = now,
                        onSessionClick = onSessionClick,
                    )
                }
            }
            Spacer(Modifier.height(DOCK_CLEARANCE + 12.dp))
        }
    }
}

@Composable
private fun DayColumn(
    modifier: Modifier,
    daySessions: List<Session>,
    maxUnit: Int,
    periods: List<Period>,
    prefs: UiPrefs,
    cellH: Dp,
    gap: Dp,
    dark: Boolean,
    todayIso: String,
    now: LocalTime,
    onSessionClick: (Session) -> Unit,
) {
    val style = LocalVisualStyle.current
    val corner = when (style) {
        AppVisualStyle.TACTILE -> RoundedCornerShape(10.dp)
        AppVisualStyle.FLUID -> RoundedCornerShape(12.dp)
        AppVisualStyle.EDITORIAL -> RoundedCornerShape(8.dp)
    }
    Column(
        modifier = modifier.padding(horizontal = 1.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        var unit = 1
        while (unit <= maxUnit) {
            val candidates = daySessions.filter { unit in it.startUnit..it.endUnit }
            val session = candidates.firstOrNull {
                it.source == com.zzupocket.app.data.whpu.WhpuExamAgenda.SOURCE_EXAM
            } ?: candidates.firstOrNull()
            if (session == null) {
                Box(Modifier.fillMaxWidth().height(cellH))
                unit += 1
                continue
            }
            val span = (session.endUnit - session.startUnit + 1).coerceIn(1, maxUnit + 1 - unit)
            CourseBlock(
                session = session,
                span = span,
                height = cellH * span + gap * (span - 1),
                prefs = prefs,
                corner = corner,
                periods = periods,
                dark = dark,
                live = prefs.liveOutlineEnabled && isLiveNow(session, periods, todayIso, now),
                onClick = onSessionClick,
            )
            unit += span
        }
    }
}

@Composable
private fun CourseBlock(
    session: Session,
    span: Int,
    height: Dp,
    prefs: UiPrefs,
    corner: Shape,
    periods: List<Period>,
    dark: Boolean,
    live: Boolean,
    onClick: (Session) -> Unit,
) {
    val context = LocalContext.current
    val style = LocalVisualStyle.current
    val isExam = session.source == com.zzupocket.app.data.whpu.WhpuExamAgenda.SOURCE_EXAM
    val hasWallpaper = prefs.backgroundPath != null
    val customArgb = remember(session.color) { parseCourseColorArgb(session.color) }
    val bgBitmap = rememberCourseBlockImage(context, session.bgImage)
    val hasBlockImage = !isExam && bgBitmap != null
    val blockOpacity = prefs.effectiveCourseBlockOpacity(hasWallpaper)

    val (rawBg, rawTitleFg, rawSubFg) = when {
        isExam -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
        )
        customArgb != null -> customCourseColors(customArgb, dark)
        live && style == AppVisualStyle.TACTILE && !hasBlockImage -> Triple(
            if (dark) TactileColors.MatteObsidianHigh else TactileColors.MatteObsidian,
            Color.White,
            Color.White.copy(alpha = 0.78f),
        )
        session.source == ScheduleRepository.SOURCE_CUSTOM -> Triple(
            planBlockColor(session.color, dark),
            MaterialTheme.colorScheme.onSurface,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        prefs.colorMode == CourseColorMode.SINGLE -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
        )
        else -> resolvePaletteCourseColors(session.courseCode, style, prefs.coursePalettePreset, dark)
    }

    val effectiveAlpha = (rawBg.alpha * blockOpacity).coerceIn(0.32f, 1f)
    val bg = rawBg.copy(alpha = effectiveAlpha)
    val titleFg = if (hasBlockImage) Color.White else rawTitleFg
    val subFg = if (hasBlockImage) Color.White.copy(alpha = 0.90f) else rawSubFg
    val needsTextShadow = hasBlockImage || (blockOpacity < 0.78f && hasWallpaper)
    val textShadow = remember(titleFg, hasBlockImage, needsTextShadow) {
        if (needsTextShadow) courseBlockTextShadow(titleFg, strong = hasBlockImage) else null
    }
    val decoration = when {
        live && style == AppVisualStyle.TACTILE -> Modifier.border(1.6.dp, TactileColors.AccentOrange, corner)
        live -> Modifier.border(prefs.liveOutlineWidth.dp, MaterialTheme.colorScheme.primary, corner)
        isExam -> Modifier.border(1.2.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f), corner)
        hasBlockImage -> Modifier.border(0.7.dp, Color.White.copy(alpha = if (dark) 0.22f else 0.45f), corner)
        style == AppVisualStyle.FLUID -> Modifier.border(
            0.6.dp,
            Color.White.copy(alpha = if (dark) 0.16f else 0.65f),
            corner,
        )
        prefs.blockBorder == BlockBorder.SOLID -> Modifier.border(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), corner)
        blockOpacity < 0.80f -> Modifier.border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), corner)
        else -> Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(corner)
            .background(bg, corner)
            .then(decoration)
            .bouncyClickable(pressedScale = 0.95f) { onClick(session) },
    ) {
        if (!isExam && bgBitmap != null) {
            Image(
                bitmap = bgBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = blockOpacity.coerceIn(0.45f, 1f),
                modifier = Modifier.fillMaxSize(),
            )
            val scrim = (session.bgScrim ?: DEFAULT_COURSE_BG_SCRIM)
                .coerceIn(MIN_COURSE_BG_SCRIM, MAX_COURSE_BG_SCRIM)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = (scrim - 0.06f).coerceAtLeast(0.18f)),
                                Color.Black.copy(alpha = (scrim + 0.08f).coerceAtMost(0.92f)),
                            ),
                        ),
                    ),
            )
        }

        if (isExam) {
            Text(
                text = "考",
                fontSize = 7.sp,
                lineHeight = 8.sp,
                color = MaterialTheme.colorScheme.onError,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .background(MaterialTheme.colorScheme.error, RoundedCornerShape(3.dp))
                    .padding(horizontal = 2.5.dp, vertical = 0.5.dp),
            )
        } else if (live && style == AppVisualStyle.TACTILE) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(TactileColors.AccentOrange),
            )
        } else if (session.experiment) {
            Text(
                text = "实",
                fontSize = 7.sp,
                lineHeight = 8.sp,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
                    .padding(horizontal = 2.5.dp, vertical = 0.5.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 3.5.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val nameFont = (prefs.courseFontSp + ScheduleText.fontAdjust(session.courseName))
                .coerceAtLeast(prefs.courseFontSp - 1.5f)
            Text(
                text = session.courseName,
                fontSize = nameFont.sp,
                lineHeight = (nameFont + 2f).sp,
                maxLines = if (span >= 2) 3 else 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
                color = titleFg,
                style = LocalTextStyle.current.copy(shadow = textShadow),
            )

            val showTeacher = !isExam && (
                prefs.courseTextMode == CourseTextMode.NAME_TEACHER_ROOM ||
                    (session.source == GmsScheduleSource.SOURCE && span >= 2)
                )
            val showRoom = isExam || prefs.courseTextMode != CourseTextMode.NAME

            if (isExam) {
                val clock = listOfNotNull(session.startTime, session.endTime)
                    .takeIf { it.size == 2 }
                    ?.joinToString("-")
                if (clock != null) {
                    Text(
                        text = clock,
                        fontSize = prefs.roomFontSp.sp,
                        lineHeight = (prefs.roomFontSp + 1.5f).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = subFg,
                        style = LocalTextStyle.current.copy(shadow = textShadow),
                    )
                }
            } else if (showTeacher && span >= 2) {
                session.teacherName?.takeIf { it.isNotBlank() }?.let { teacher ->
                    Text(
                        text = teacher,
                        fontSize = prefs.roomFontSp.sp,
                        lineHeight = (prefs.roomFontSp + 1.5f).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = subFg,
                        style = LocalTextStyle.current.copy(shadow = textShadow),
                    )
                }
            }

            if (showRoom) {
                val cleanRoom = ScheduleText.tidyPlace(session.roomText)
                if (!cleanRoom.isNullOrBlank()) {
                    val roomText = ScheduleText.abbreviatePlace(
                        cleanRoom,
                        maxWeighted = if (span >= 2) 22 else 10,
                    ) ?: cleanRoom
                    val roomFont = (prefs.roomFontSp + ScheduleText.fontAdjust(roomText))
                        .coerceAtLeast(prefs.roomFontSp - 1f)
                    Text(
                        text = "@$roomText",
                        fontSize = roomFont.sp,
                        lineHeight = (roomFont + 1.5f).sp,
                        maxLines = if (span >= 2) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        color = subFg,
                        style = LocalTextStyle.current.copy(shadow = textShadow),
                    )
                }
            }
        }
    }
}

/** 副行的种类：教师 / 地点（地点才享受换行与缩写待遇） */
private object SlotText {
    enum class Kind { TEACHER, ROOM }
}

/**
 * 编辑框里的一个教室字段：同一时段里**教室相同**的教学周合成一组；
 * 单双周换教室（单周 302、双周 405）会拆成多组、各自带周次，
 * 覆盖键随之带上周次，互不串扰。[wholeSlot] = 该时段只有一种教室 → 一条覆盖管全部周。
 */
internal data class RoomEditSlot(
    val weekday: Int,
    val startUnit: Int,
    val endUnit: Int,
    val room: String?,
    val weeks: List<Int>,
    val wholeSlot: Boolean,
) {
    /** 与 [DisplayOverridesView.rooms] / [ScheduleViewModel.applyDisplayEdits] 约定的键 */
    val editKey: String
        get() = "$weekday|$startUnit" +
            (if (wholeSlot) "" else "|" + weeks.joinToString(","))

    /** 初始值：精确周的覆盖 → 全部周的覆盖 → 教务原值 */
    fun initialValue(rooms: Map<String, String>): String =
        rooms[editKey] ?: rooms["$weekday|$startUnit"] ?: room.orEmpty()
}

/** 按「时段 → 教室」两级归并出可编辑字段（与详情页分时段明细同一套思路） */
internal fun roomEditSlots(sessions: List<Session>): List<RoomEditSlot> =
    sessions.groupBy { it.weekday to it.startUnit }
        .flatMap { (slot, sameSlot) ->
            val byRoom = sameSlot.groupBy { it.roomText ?: "" }
            val groups = (if (byRoom.size == 1) listOf(sameSlot) else byRoom.values.toList())
                .map { g ->
                    val head = g.first()
                    RoomEditSlot(
                        weekday = slot.first,
                        startUnit = slot.second,
                        endUnit = head.endUnit,
                        room = head.roomText,
                        weeks = g.map { it.weekIndex }.distinct().sorted(),
                        wholeSlot = byRoom.size == 1,
                    )
                }
            groups
        }
        .sortedWith(compareBy({ it.weekday }, { it.startUnit }, { it.weeks.firstOrNull() ?: 0 }))

/**
 * 编辑一门课的**本地显示**（issue #6 保底）：课程名 + 各时段教室。
 * 只改本机显示，教务刷新不会覆盖；留空 = 恢复教务原值。
 * 同一时段不同周教室不同时按教室拆成多个字段（键带周次），不会互相覆盖。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditDisplayDialog(
    course: Course,
    overrides: DisplayOverridesView?,
    onDismiss: () -> Unit,
    onSave: (String, Map<String, String>) -> Unit,
) {
    var name by remember(course) { mutableStateOf(overrides?.name ?: course.nameZh) }
    val slots = remember(course) { roomEditSlots(course.sessions) }
    val rooms = remember(course) {
        val initial = slots.associate { it.editKey to it.initialValue(overrides?.rooms ?: emptyMap()) }
        mutableStateMapOf(*initial.toList().toTypedArray())
    }
    // 多教室的时段（单双周换教室这类）要提示一次，用户才知道为什么拆成了几个字段
    val multiSlots = remember(course) {
        slots.groupBy { it.weekday to it.startUnit }
            .filterValues { it.size > 1 }
            .map { it.key }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑显示（仅本机）") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "改的是显示，不改教务数据；刷新课表不会被覆盖。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("课程名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                slots.forEachIndexed { i, s ->
                    val key = s.editKey
                    if ((s.weekday to s.startUnit) in multiSlots &&
                        slots.getOrNull(i - 1)?.let { it.weekday to it.startUnit } != (s.weekday to s.startUnit)
                    ) {
                        Text(
                            text = "该时段不同周教室不同，已按周拆分：",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = if (s.wholeSlot) {
                            "${ScheduleText.weekdayName(s.weekday)} ${s.startUnit}-${s.endUnit} 节"
                        } else {
                            "${ScheduleText.weekdayName(s.weekday)} ${s.startUnit}-${s.endUnit} 节 · " +
                                ScheduleText.compressWeeks(s.weeks)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = rooms[key].orEmpty(),
                        onValueChange = { rooms[key] = it.take(20) },
                        label = { Text("教室（清空恢复默认）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), rooms.toMap()) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 这节课此刻正在上 —— 供「正在上的课」描边使用。按真实日期判断，调休也正确。 */
private fun isLiveNow(
    s: Session,
    periods: List<Period>,
    todayIso: String,
    now: LocalTime,
): Boolean {
    if (s.date != todayIso) return false
    val startText = periods.firstOrNull { it.indexNo == s.startUnit }?.startText ?: s.startTime ?: return false
    val endText = periods.firstOrNull { it.indexNo == s.endUnit }?.endText ?: s.endTime ?: return false
    val start = runCatching { LocalTime.parse(startText) }.getOrNull() ?: return false
    val end = runCatching { LocalTime.parse(endText) }.getOrNull() ?: return false
    return !now.isBefore(start) && !now.isAfter(end)
}

/** 按课程代码取色：色相由哈希决定，明度按深浅色模式调整，保证文字始终可读 */
private fun courseColor(code: String, dark: Boolean): Color {
    val hue = (((code.hashCode() % 360) + 360) % 360).toFloat()
    return if (dark) {
        Color.hsl(hue, 0.35f, 0.26f)
    } else {
        Color.hsl(hue, 0.55f, 0.88f)
    }
}

/**
 * 圆角虚线描边。
 *
 * Compose 没有内置虚线组件，用 drawBehind + dashPathEffect 自己画。
 * 虚线用来把相邻、颜色接近的课程块分开，避免连成一片看不出边界。
 */
private fun Modifier.dashedBorder(
    color: Color,
    dash: Dp = 4.dp,
    gap: Dp = 3.dp,
    strokeWidth: Dp = 1.dp,
    radius: Dp = 6.dp,
): Modifier = drawBehind {
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(radius.toPx(), radius.toPx()),
        style = Stroke(
            width = strokeWidth.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx())),
        ),
    )
}

@Composable
private fun NoSemesterBlock(
    loggedIn: Boolean,
    loading: Boolean,
    gradMode: Boolean,
    gmsLessons: List<com.zzupocket.app.data.gms.GradLesson>,
    gmsBusy: Boolean,
    gmsError: String?,
    gmsDialogOpen: Boolean,
    onLogin: () -> Unit,
    onRefresh: () -> Unit,
    onGmsLogin: () -> Unit,
    onGmsRefresh: () -> Unit,
    onGmsDialogDismiss: () -> Unit,
    onGmsAdopt: () -> Unit,
    onGradFallback: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            // 研究生：本科教务对这个账号没有角色，课表在研究生院那套系统里。
            // 这里显示的是「本周课表」—— 那个接口由服务端按当前周返回，所以不需要日期。
            gradMode -> {
                Text("研究生课表", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "你的账号在本科教务里没有课表权限 —— 研究生课表在研究生院系统里。" +
                        "登录用的是学校统一身份认证，密码输在学校自己的页面上。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                when {
                    gmsBusy -> CircularProgressIndicator(modifier = Modifier.size(26.dp))
                    gmsLessons.isEmpty() -> Button(onClick = onGmsLogin) { Text("登录研究生系统") }
                    else -> {
                        gmsLessons
                            .sortedWith(compareBy({ it.weekday }, { it.period }))
                            .forEach { l ->
                                Text(
                                    "周${weekdayZh(l.weekday)} · 第${l.period}节 · ${l.courseName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onGmsRefresh) { Text("刷新本周课表") }
                    }
                }
                if (gmsError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        gmsError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (gmsDialogOpen) {
                    com.zzupocket.app.ui.diag.GmsProbeDialog(
                        onDismiss = onGmsDialogDismiss,
                        onReport = { onGmsAdopt() },
                        loginMode = true,
                    )
                }
            }

            loading -> {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(12.dp))
                Text("正在获取课表…", style = MaterialTheme.typography.bodyMedium)
            }

            !loggedIn -> {
                Text("登录后查看课表", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onLogin) {
                    Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("登录")
                }
            }

            else -> {
                Text("暂时没有课表数据", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRefresh) { Text("重新获取") }
            }
        }

        // 兜底入口：学籍探测判不出来（校外网络、接口异常等）时，这里是他唯一的出路。
        // 做成次要的文字按钮放在最下面：本科生课表正常时压根到不了这个页面，不会被打扰。
        if (!gradMode) {
            Spacer(Modifier.height(22.dp))
            TextButton(onClick = onGradFallback) {
                Text("我是研究生，课表在研究生院系统")
            }
        }
    }
}

/** 1..7 → 一..日 */
private fun weekdayZh(d: Int): String = when (d) {
    1 -> "一"
    2 -> "二"
    3 -> "三"
    4 -> "四"
    5 -> "五"
    6 -> "六"
    else -> "日"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CourseDetailSheet(
    course: Course,
    weekIndex: Int,
    selectedSession: Session? = null,
    palettePreset: CoursePalettePreset = CoursePalettePreset.STYLE_DEFAULT,
    onDismiss: () -> Unit,
    /** 该课的显示覆盖（issue #6 保底）；有则显示「已自定义」与编辑/恢复入口 */
    overrides: DisplayOverridesView? = null,
    onApplyEdits: ((Course, String, Map<String, String>) -> Unit)? = null,
    onApplyAppearance: ((Course, String?, String?, Float?) -> Unit)? = null,
    onResetOverrides: ((Course) -> Unit)? = null,
    activeReschedule: CourseReschedule? = null,
    onOpenReschedule: ((Session) -> Unit)? = null,
    onRevertReschedule: ((String) -> Unit)? = null,
) {
    var editOpen by remember(course) { mutableStateOf(false) }
    var appearanceOpen by remember(course) { mutableStateOf(false) }
    if (editOpen && onApplyEdits != null) {
        EditDisplayDialog(
            course = course,
            overrides = overrides,
            onDismiss = { editOpen = false },
            onSave = { name, rooms ->
                onApplyEdits(course, name, rooms)
                editOpen = false
            },
        )
    }
    if (appearanceOpen && onApplyAppearance != null) {
        CourseAppearanceDialog(
            course = course,
            palettePreset = palettePreset,
            initialColor = overrides?.color,
            initialBgImage = overrides?.bgImage,
            initialBgScrim = overrides?.bgScrim,
            onDismiss = { appearanceOpen = false },
            onSave = { colorHex, bgImage, bgScrim ->
                onApplyAppearance(course, colorHex, bgImage, bgScrim)
                appearanceOpen = false
            },
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.nameZh,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (activeReschedule != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "已调课",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f),
                                RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                if (overrides?.any == true) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "已自定义",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            if (activeReschedule != null) {
                val origUnits = if (activeReschedule.origStartUnit == activeReschedule.origEndUnit) {
                    "第${activeReschedule.origStartUnit}节"
                } else {
                    "${activeReschedule.origStartUnit}-${activeReschedule.origEndUnit}节"
                }
                val notePart = activeReschedule.note?.let { " · $it" }.orEmpty()
                Text(
                    text = "原安排：第${activeReschedule.origWeekIndex}周 周${CourseRescheduleEngine.weekdayZh(activeReschedule.origWeekday)} $origUnits$notePart",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            // 显示编辑、外观配色与单节调课入口
            if (onApplyEdits != null || onApplyAppearance != null || (selectedSession != null && onOpenReschedule != null)) {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (onApplyAppearance != null) {
                        TextButton(onClick = { appearanceOpen = true }) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (overrides?.color != null || overrides?.bgImage != null) "改配色/背景" else "配色与背景",
                            )
                        }
                    }
                    if (selectedSession != null && onOpenReschedule != null) {
                        TextButton(onClick = { onOpenReschedule(selectedSession) }) {
                            Icon(Icons.Filled.SwapHoriz, contentDescription = null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (activeReschedule != null) "修改调课" else "调课 / 停课")
                        }
                    }
                    if (activeReschedule != null && onRevertReschedule != null) {
                        TextButton(onClick = { onRevertReschedule(activeReschedule.id) }) {
                            Text("恢复原安排", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (onApplyEdits != null) {
                        TextButton(onClick = { editOpen = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (overrides?.name != null || overrides?.rooms?.isNotEmpty() == true) "改显示" else "编辑显示")
                        }
                        if (overrides?.any == true && onResetOverrides != null) {
                            TextButton(onClick = { onResetOverrides(course) }) { Text("恢复默认") }
                        }
                    }
                }
            }
            val teachers = course.currentTeachers(weekIndex, selectedSession)
            DetailRow(if (selectedSession != null) "本次授课教师" else "本周授课教师",
                teachers.joinToString("、").ifEmpty {
                    if (course.teachingSessions(weekIndex, selectedSession).isEmpty()) "本周无课" else "未提供"
                })
            val rooms = course.roomTexts.mapNotNull { ScheduleText.tidyPlace(it) }.distinct()
            if (rooms.isNotEmpty()) DetailRow("地点", rooms.joinToString("、"))
            val clock = course.sessions.firstOrNull()?.let { s ->
                listOfNotNull(s.startTime, s.endTime).takeIf { it.size == 2 }?.joinToString("–")
            }
            DetailRow("时间", listOfNotNull(ScheduleText.timeSlots(course.slots), clock).joinToString(" · "))
            DetailRow("周次", ScheduleText.compressWeeks(course.weeks))
            // 研究生课程没有课程号时，mapper 会用课程名当 key；别把课程名再显示成"课程代码"
            if (course.code.isNotBlank() && course.code != course.nameZh) {
                DetailRow("课程代码", course.code)
            }
            course.openDepartment?.takeIf { it.isNotBlank() }?.let { DetailRow("开课院系", it) }

            // 计划 vs 实际：计划 = 每周课表时长，实际 = 这门课累计的番茄钟时长
            CourseFocusSection(course = course, onStartFocus = onDismiss)

            // 按「时段 → (地点, 教师)」归并：整学期都一样就只列一行，真的不同才拆开。
            // 只有一行时没必要显示（上面的汇总已经说清楚了）。
            val slotLines = course.teachingSessions(weekIndex, selectedSession).toSlotLines()
            if (slotLines.size > 1) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("本周分时段明细", style = MaterialTheme.typography.titleSmall)
                slotLines.forEach { line ->
                    val unitText =
                        if (line.startUnit == line.endUnit) "${line.startUnit}节"
                        else "${line.startUnit}-${line.endUnit}节"
                    val detail = listOfNotNull(
                        line.room,
                        line.teacher,
                        ScheduleText.compressWeeks(line.weeks),
                    ).joinToString(" · ")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(
                            text = "${ScheduleText.weekdayName(line.weekday)} $unitText",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.width(104.dp),
                        )
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 课程详情里的「计划 vs 实际」。
 *
 * 计划 = 每周课表上这门课的时长；实际 = 这门课累计的番茄钟专注时长。
 * 关联靠 [Session] 的 contextRef（`course:<key>`）—— 从课表点"开始专注"时写进去的。
 */
@Composable
private fun CourseFocusSection(course: Course, onStartFocus: () -> Unit) {
    val records by AppGraph.focusRepository
        .observeRecords(0L)
        .collectAsStateWithLifecycle(initialValue = emptyList<FocusRecord>())

    val ref = "course:${course.key}"
    val focusedSeconds = records
        .filter { it.contextRef == ref && it.phase == Phase.FOCUS }
        .sumOf { it.actualSeconds }
    val plannedMinutes = course.sessions
        .distinctBy { Triple(it.weekday, it.startUnit, it.endUnit) }
        .sumOf { minutesBetween(it.startTime, it.endTime) }

    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text("计划 vs 实际", style = MaterialTheme.typography.titleSmall)
    if (plannedMinutes > 0) {
        DetailRow("每周课时", FocusStats.humanDuration(plannedMinutes * 60))
    }
    DetailRow(
        "番茄钟累计",
        if (focusedSeconds > 0) FocusStats.humanDuration(focusedSeconds) else "还没有记录",
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = {
            startFocusFor(name = course.nameZh, contextRef = ref)
            onStartFocus()
        }) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("开始专注（标签：${course.nameZh}）")
        }
    }
}

/** "08:00" + "09:40" → 100 分钟；拿不到时间就返回 0 */
private fun minutesBetween(start: String?, end: String?): Int {
    val a = parseHhmm(start) ?: return 0
    val b = parseHhmm(end) ?: return 0
    return (b - a).coerceAtLeast(0)
}

private fun parseHhmm(text: String?): Int? {
    val raw = text?.trim().orEmpty()
    val parts = raw.split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SemesterSheet(
    semesters: List<Semester>,
    selectedId: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Text(
                "选择学期",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            semesters.groupBy { it.schoolYear }.forEach { (year, list) ->
                Text(
                    text = year.ifBlank { "其他" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                list.forEach { s ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable { onPick(s.id) },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = s.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            if (s.isCurrent) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "本学期",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (s.id == selectedId) {
                                Text(
                                    "当前",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
private fun WeekPickerDialog(
    weeks: List<Int>,
    current: Int,
    actualWeek: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳转到教学周") },
        text = {
            val cellWidth = 48.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                maxItemsInEachRow = 6,
            ) {
                weeks.forEach { w ->
                    val selected = w == current
                    Box(
                        modifier = Modifier
                            .width(cellWidth)
                            .heightIn(min = 56.dp)
                            .background(
                                color = when {
                                    w == actualWeek -> MaterialTheme.colorScheme.primary
                                    selected -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable { onPick(w) }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val textColor = when {
                            w == actualWeek -> MaterialTheme.colorScheme.onPrimary
                            selected -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$w", style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                fontWeight = if (w == actualWeek) FontWeight.Bold else FontWeight.Normal)
                            if (w == actualWeek || selected) Text(
                                if (w == actualWeek) "本周" else "查看",
                                style = MaterialTheme.typography.labelSmall, color = textColor,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
