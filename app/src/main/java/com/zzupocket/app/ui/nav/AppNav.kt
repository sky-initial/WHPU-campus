package com.zzupocket.app.ui.nav

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.prefs.UiPrefs
import com.zzupocket.app.data.update.AppUpdate
import com.zzupocket.app.data.update.UpdateCenter
import com.zzupocket.app.data.whpu.WhpuCampusService
import com.zzupocket.app.ui.about.WhpuAboutScreen
import com.zzupocket.app.ui.about.WhpuUpdateDialog
import com.zzupocket.app.ui.campus.CampusServiceScreen
import com.zzupocket.app.ui.campus.LibraryServicesScreen
import com.zzupocket.app.ui.campus.WhpuMoreScreen
import com.zzupocket.app.ui.focus.FocusScreen
import com.zzupocket.app.ui.focus.FocusStatsScreen
import com.zzupocket.app.ui.schedule.BackgroundCropScreen
import com.zzupocket.app.ui.schedule.CourseOverviewScreen
import com.zzupocket.app.ui.schedule.DisplaySettingsScreen
import com.zzupocket.app.ui.schedule.PeriodSettingsScreen
import com.zzupocket.app.ui.schedule.ScheduleExportDialog
import com.zzupocket.app.ui.schedule.ScheduleScreen
import com.zzupocket.app.ui.schedule.WallpaperLayers
import com.zzupocket.app.ui.schedule.rememberScheduleBackground
import com.zzupocket.app.ui.settings.AppearanceScreen
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.today.TodayScreen

enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    /** 未选中态用线性版本（M3 惯例：outlined ↔ filled 区分选中），悬浮胶囊 dock 用 */
    val outlinedIcon: ImageVector,
) {
    TODAY(AppRoutes.TODAY, "今天", Icons.Filled.Today, Icons.Outlined.Today),
    SCHEDULE(AppRoutes.SCHEDULE, "课表", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    FOCUS(AppRoutes.FOCUS, "专注", Icons.Filled.Timer, Icons.Outlined.Timer),
    CAMPUS(AppRoutes.CAMPUS, "更多", Icons.Filled.Apps, Icons.Outlined.Apps),
}

/** 非 tab 的全屏页面：这些路由下不显示底部导航栏 */
private const val ROUTE_LOGIN = "login"
private const val ROUTE_EXAMS = AppRoutes.EXAMS
private const val ROUTE_EXAM_LOGIN = "exam_login"
private const val ROUTE_GRADES = "grades"
private const val ROUTE_GRADE_LOGIN = "grade_login"
private const val ROUTE_DIAGNOSTICS = "diagnostics"
private const val ROUTE_OVERVIEW = "course_overview"
private const val ROUTE_DISPLAY = "display_settings"
private const val ROUTE_FOCUS_STATS = "focus_stats"
private const val ROUTE_BG_CROP = "background_crop"

// 这两个路由同时被桌面小组件用到（点电量去电费页、点余额去校园卡页），
// 所以统一从 AppRoutes 取，避免两边各写一份字面量、改名时静默失效。
private const val ROUTE_ELECTRICITY = AppRoutes.ELECTRICITY
private const val ROUTE_CARD = AppRoutes.CARD
private const val ROUTE_LIBRARY = "library_web"
private const val ROUTE_ABOUT = "about"
private const val ROUTE_APPEARANCE = "appearance"

/** "重新裁剪"时用这个占位值代替相册 URI */
private const val CROP_SOURCE_SAVED = "saved"

@Composable
fun AppNav(initialRoute: String? = null, routeToken: Int = 0) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = Destination.entries.any { it.route == currentRoute }

    /**
     * 切到某个 tab。
     *
     * ⚠️ **所有"进 tab"的路径都必须走这里**，包括桌面小组件带进来的路由。
     *
     * 曾经小组件是用裸 `navController.navigate("schedule")` 把课表压栈的，
     * 绕过了下面这套 saveState/restoreState 记账；结果"今天"那一格保存的回退栈里
     * 夹着一个课表条目，之后每次点「今天」都会被 `restoreState` 原样恢复成课表 ——
     * 表现出来就是"从组件进来以后点今天没反应"（真机复现：课表页点今天仍在课表页，
     * 从专注页点今天又被弹回课表页）。对照组：正常从今天页点课表再点回来，一切正常。
     */
    fun switchTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // 桌面小组件点进来时带的路由（点课表 → 课表页、点电量 → 电费页、点余额 → 校园卡页）。
    //
    // 刻意**不把它当成 NavHost 的 startDestination**：那样返回栈里就只剩目标页一个，
    // 按返回键会直接退出 App。这里是先落到今天页（startDestination），再把目标页压上去 ——
    // 和用户从「更多 → 电费」点进去的手感一致，返回键回到今天页。
    //
    // routeToken 每收到一次组件点击就 +1：同一个路由连点两次也得能再跳一次
    // （只拿路由字符串当 key 的话值没变、effect 不重跑，看起来就是"点组件没反应"）。
    LaunchedEffect(initialRoute, routeToken) {
        if (initialRoute == null || initialRoute == Destination.TODAY.route) return@LaunchedEffect
        if (Destination.entries.any { it.route == initialRoute }) {
            // tab 路由：必须和点底栏走同一条路径，否则会污染 tab 的 save/restore 状态（见 switchTab）
            switchTab(initialRoute)
        } else {
            // 非 tab 的整页（电费/校园卡）：就是普通压栈，和 App 内点进去一样
            navController.navigate(AppRoutes.widgetDestination(initialRoute))
        }
    }

    val context = LocalContext.current
    val prefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = UiPrefs())

    // 壁纸只认「课表」这一页；切到别的 tab 就不画
    val wallpaperActive = currentRoute == Destination.SCHEDULE.route &&
        prefs.backgroundPath != null
    val wallpaper = rememberScheduleBackground(
        context = context,
        path = prefs.backgroundPath.takeIf { wallpaperActive },
        version = prefs.backgroundVersion,
    )
    val transparentBar = wallpaperActive && wallpaper != null && prefs.wallpaperNavBar
    val dark = LocalIsDarkTheme.current
    val dockAlpha = when {
        transparentBar -> 0.42f
        dark -> 0.92f
        else -> 0.94f
    }
    val dockContainerColor = if (dark) {
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = dockAlpha)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = dockAlpha)
    }
    val tabRoutes = remember { Destination.entries.map { it.route }.toSet() }

    // 「更多」图标的更新红点：开屏静默查一次（MainActivity），更多页手动查也共享同一份状态。
    // 判定口径在 AppUpdate.shouldShowDot：屏蔽只认具体版本，之后出的新版仍会提醒。
    val currentVersion = remember { AppUpdate.localVersion(context) }
    val remoteRelease by UpdateCenter.release.collectAsState(initial = null)
    val mutedVersion by UpdateCenter.mutedVersion.collectAsState(initial = null)
    val hasUpdate = AppUpdate.shouldShowDot(currentVersion, remoteRelease?.version, mutedVersion)

    Box(
        Modifier
            .fillMaxSize()
            // 悬浮胶囊四周露出的 window 底色默认纯白，和动态取色后的页面 surface
            // （带主题色调）对不上——尤其 dock 脚下那条，看着像"另一块白色"。
            // 浅色壁纸模式下这层被壁纸盖住，无感；普通页面统一成主题 surface。
            .background(MaterialTheme.colorScheme.surface),
    ) {
        // ①～③ 壁纸图层：铺满整屏，包括顶部栏和底部导航栏的下面
        if (wallpaperActive && wallpaper != null) {
            WallpaperLayers(image = wallpaper, prefs = prefs)
        }

        // ④ 页面内容。外壳透明；**不再挂 Scaffold.bottomBar** —— 那会把内容区
        // 扣掉 dock 高度，滚动到底就能看出底部"被占用了一块"（用户 10-26 反馈）。
        // dock 改为下面的覆盖层：内容全高铺满，滚动时从胶囊底下穿过，才是真悬浮。
        Scaffold(
            // ⚠️ 把外层内边距全量清零：顶部内边距由各页面自己的 TopAppBar 处理，
            // 底部由覆盖层自己的 navigationBarsPadding 处理。
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding)) {
                NavHost(
                    navController = navController,
                    startDestination = Destination.TODAY.route,
                    enterTransition = {
                        val isTabSwitch = initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes
                        if (isTabSwitch) {
                            fadeIn(animationSpec = tween(160, easing = FastOutSlowInEasing))
                        } else {
                            slideInHorizontally(
                                initialOffsetX = { it / 10 },
                                animationSpec = tween(220, easing = FastOutSlowInEasing),
                            ) + fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing))
                        }
                    },
                    exitTransition = {
                        val isTabSwitch = initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes
                        if (isTabSwitch) {
                            fadeOut(animationSpec = tween(140, easing = FastOutSlowInEasing))
                        } else {
                            fadeOut(animationSpec = tween(160, easing = FastOutSlowInEasing))
                        }
                    },
                    popEnterTransition = {
                        fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing))
                    },
                    popExitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { it / 10 },
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                        ) + fadeOut(animationSpec = tween(160, easing = FastOutSlowInEasing))
                    },
                ) {
                composable(Destination.TODAY.route) {
                    TodayScreen(
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                        onOpenDiagnostics = { navController.navigate(ROUTE_DIAGNOSTICS) },
                        onOpenSchedule = { switchTab(Destination.SCHEDULE.route) },
                        onOpenExams = { navController.navigate(AppRoutes.CURRENT_EXAMS) },
                        onOpenElectricity = { navController.navigate(ROUTE_ELECTRICITY) },
                        onOpenCard = { navController.navigate(ROUTE_CARD) },
                        onOpenLibrary = { navController.navigate(ROUTE_LIBRARY) },
                    )
                }
                composable(Destination.SCHEDULE.route) {
                    ScheduleScreen(
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                        onOpenOverview = { semesterId ->
                            navController.navigate("$ROUTE_OVERVIEW/$semesterId")
                        },
                        onOpenDisplaySettings = { navController.navigate(ROUTE_DISPLAY) },
                    )
                }
                composable(Destination.FOCUS.route) {
                    FocusScreen(onOpenStats = { navController.navigate(ROUTE_FOCUS_STATS) })
                }
                composable(Destination.CAMPUS.route) {
                    var showExport by remember { mutableStateOf(false) }
                    var showUpdate by remember { mutableStateOf(false) }
                    if (showExport) {
                        ScheduleExportDialog(onDismiss = { showExport = false })
                    }
                    if (showUpdate) {
                        WhpuUpdateDialog(currentVersion = currentVersion, onDismiss = { showUpdate = false })
                    }
                    WhpuMoreScreen(
                        currentVersion = currentVersion,
                        remoteVersion = remoteRelease?.version,
                        hasUpdate = hasUpdate,
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                        onOpenGrades = { navController.navigate(ROUTE_GRADES) },
                        onOpenExams = { navController.navigate(ROUTE_EXAMS) },
                        onOpenExport = { showExport = true },
                        onOpenClassDnd = { navController.navigate(AppRoutes.CLASS_DND) },
                        onOpenCard = { navController.navigate(ROUTE_CARD) },
                        onOpenElectricity = { navController.navigate(ROUTE_ELECTRICITY) },
                        onOpenLibrary = { navController.navigate(ROUTE_LIBRARY) },
                        onOpenAppearance = { navController.navigate(ROUTE_APPEARANCE) },
                        onOpenUpdate = { showUpdate = true },
                        onOpenAbout = { navController.navigate(ROUTE_ABOUT) },
                    )
                }
                composable(AppRoutes.CLASS_DND) {
                    com.zzupocket.app.ui.dnd.ClassDndScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_APPEARANCE) {
                    AppearanceScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_ABOUT) {
                    var showUpdate by remember { mutableStateOf(false) }
                    if (showUpdate) {
                        WhpuUpdateDialog(currentVersion = currentVersion, onDismiss = { showUpdate = false })
                    }
                    WhpuAboutScreen(
                        currentVersion = currentVersion,
                        onBack = { navController.popBackStack() },
                        onCheckUpdate = { showUpdate = true },
                    )
                }
                composable(
                    route = "$ROUTE_OVERVIEW/{semesterId}",
                    arguments = listOf(navArgument("semesterId") { type = NavType.IntType }),
                ) { entry ->
                    val semesterId = entry.arguments?.getInt("semesterId") ?: return@composable
                    CourseOverviewScreen(
                        semesterId = semesterId,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(ROUTE_DISPLAY) {
                    DisplaySettingsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenCrop = { uri ->
                            navController.navigate("$ROUTE_BG_CROP/${Uri.encode(uri.toString())}")
                        },
                        onRecrop = {
                            navController.navigate("$ROUTE_BG_CROP/$CROP_SOURCE_SAVED")
                        },
                        // 「课程总览」从顶栏移到设置页里（顶栏只留一个设置入口）
                        onOpenOverview = { semesterId ->
                            navController.navigate("$ROUTE_OVERVIEW/$semesterId")
                        },
                        onOpenPeriods = { semesterId -> navController.navigate("period_settings/$semesterId") },
                    )
                }
                composable("period_settings/{semesterId}") { entry ->
                    val id = entry.arguments?.getString("semesterId")?.toIntOrNull() ?: return@composable
                    PeriodSettingsScreen(id, onBack = { navController.popBackStack() })
                }
                composable(
                    route = "$ROUTE_BG_CROP/{source}",
                    arguments = listOf(navArgument("source") { type = NavType.StringType }),
                ) { entry ->
                    val raw = entry.arguments?.getString("source") ?: return@composable
                    BackgroundCropScreen(
                        sourceUri = if (raw == CROP_SOURCE_SAVED) {
                            null
                        } else {
                            Uri.parse(Uri.decode(raw))
                        },
                        useSavedSource = raw == CROP_SOURCE_SAVED,
                        // 裁剪完回设置页，能立刻看到缩略图和三个滑块的效果
                        onSaved = { navController.popBackStack() },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(ROUTE_FOCUS_STATS) {
                    FocusStatsScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_ELECTRICITY) {
                    com.zzupocket.app.ui.campus.WhpuElectricityScreen(onBack = { navController.popBackStack() },
                        onLogin = { navController.navigate(AppRoutes.ELECTRICITY_WEB) })
                }
                composable(AppRoutes.ELECTRICITY_WEB) {
                    CampusServiceScreen(WhpuCampusService.ELECTRICITY, onBack = { navController.popBackStack() },
                        onElectricitySignedIn = { navController.popBackStack() })
                }
                composable(ROUTE_CARD) {
                    com.zzupocket.app.ui.campus.WhpuCardScreen(onBack = { navController.popBackStack() },
                        onLogin = { navController.navigate(AppRoutes.CARD_WEB) })
                }
                composable(AppRoutes.CARD_WEB) {
                    CampusServiceScreen(WhpuCampusService.CARD, onBack = { navController.popBackStack() },
                        onCardSaved = { navController.popBackStack() })
                }
                composable(ROUTE_LIBRARY) {
                    LibraryServicesScreen(onBack = { navController.popBackStack() },
                        onSeat = { navController.navigate(AppRoutes.SEAT) })
                }
                composable(AppRoutes.SEAT) {
                    CampusServiceScreen(WhpuCampusService.SEAT, onBack = { navController.popBackStack() })
                }
                listOf(ROUTE_EXAMS, AppRoutes.CURRENT_EXAMS).forEach { route ->
                    composable(route) {
                        com.zzupocket.app.ui.exams.WhpuExamScreen(
                            onBack = { navController.popBackStack() },
                            onLogin = { navController.navigate(ROUTE_EXAM_LOGIN) },
                            preferCurrentTerm = route == AppRoutes.CURRENT_EXAMS,
                        )
                    }
                }
                composable(ROUTE_EXAM_LOGIN) {
                    com.zzupocket.app.ui.login.WhpuLoginScreen(
                        onBack = { navController.popBackStack() },
                        onImported = { navController.popBackStack() }, signInOnly = true, queryName = "考试安排",
                    )
                }
                composable(ROUTE_GRADES) {
                    com.zzupocket.app.ui.grades.WhpuGradeScreen(
                        onBack = { navController.popBackStack() },
                        onLogin = { navController.navigate(ROUTE_GRADE_LOGIN) },
                    )
                }
                composable(ROUTE_GRADE_LOGIN) {
                    com.zzupocket.app.ui.login.WhpuLoginScreen(
                        onBack = { navController.popBackStack() },
                        onImported = { navController.popBackStack() }, signInOnly = true,
                    )
                }
                composable(ROUTE_LOGIN) {
                    com.zzupocket.app.ui.login.WhpuLoginScreen(
                        onBack = { navController.popBackStack() },
                        onImported = { navController.popBackStack(); switchTab(Destination.SCHEDULE.route) },
                    )
                }
                composable(ROUTE_DIAGNOSTICS) {
                    UnavailableCampusService()
                }
                }

                // ⑤ 悬浮胶囊 dock —— 覆盖层（对齐内容 Box 的底部）：
                // 所有页面同一配方：半透明面板 + 玻璃边 + 窄软落地影。
                // 之前的深度线索教训仍有效（阴影=tonal 大面积泛光的错，不是阴影本身的错；
                // 窄软方向影 + 上缘受光的 bevel 才是"物体浮在纸上"的读法）。
                // 现在它不再吃掉内容区，滚动内容从胶囊底下穿过 —— 真正的悬浮。
                if (showBottomBar) {
                    Box(Modifier.align(Alignment.BottomCenter)) {
                        Surface(
                            shape = RoundedCornerShape(30.dp),
                            color = dockContainerColor,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            border = BorderStroke(
                                0.6.dp,
                                Brush.verticalGradient(
                                    if (dark) {
                                        listOf(
                                            Color.White.copy(alpha = 0.16f),
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                        )
                                    } else {
                                        listOf(
                                            Color.White.copy(alpha = 0.7f),
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                        )
                                    },
                                ),
                            ),
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                                .fillMaxWidth()
                                .height(62.dp)
                                .shadow(
                                    elevation = if (dark) 10.dp else 6.dp,
                                    shape = RoundedCornerShape(30.dp),
                                    ambientColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.12f),
                                    spotColor = Color.Black.copy(alpha = if (dark) 0.5f else 0.14f),
                                    clip = false,
                                ),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Destination.entries.forEach { destination ->
                                    val selected = currentRoute == destination.route
                                    val pillColor by animateColorAsState(
                                        targetValue = if (selected) {
                                            if (dark) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                            } else {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                            }
                                        } else {
                                            Color.Transparent
                                        },
                                        animationSpec = tween(180),
                                        label = "dockPill",
                                    )
                                    val contentColor by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        animationSpec = tween(180),
                                        label = "dockTint",
                                    )
                                    val scale by animateFloatAsState(
                                        targetValue = if (selected) 1.04f else 1f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                        label = "dockScale",
                                    )
                                    val interaction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clickable(
                                                interactionSource = interaction,
                                                indication = null,
                                                onClick = { switchTab(destination.route) },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .graphicsLayer {
                                                    scaleX = scale
                                                    scaleY = scale
                                                }
                                                .clip(RoundedCornerShape(22.dp))
                                                .background(pillColor)
                                                .padding(horizontal = 14.dp, vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Box {
                                                Icon(
                                                    if (selected) destination.icon else destination.outlinedIcon,
                                                    contentDescription = destination.label,
                                                    tint = contentColor,
                                                    modifier = Modifier.size(21.dp),
                                                )
                                                if (destination == Destination.CAMPUS && hasUpdate) {
                                                    Box(
                                                        Modifier
                                                            .align(Alignment.TopEnd)
                                                            .offset(x = 3.dp, y = (-2).dp)
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.error),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(1.dp))
                                            Text(
                                                text = destination.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = contentColor,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnavailableCampusService() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("该校园服务暂未接入")
    }
}

/**
 * 悬浮 dock 为「滚动内容」预留下的底部余量：胶囊 56 + 上下边距 16 = 72，再加 16 呼吸。
 * dock 是覆盖层后内容全高滚动（从胶囊底下穿过），达各滚动容器把这个值挂到
 * contentPadding 上，**最后一条内容才能完整滚出胶囊、不再永远压在 dock 底下**。
 */
val DOCK_CLEARANCE = 96.dp
