package com.zzupocket.app.ui.schedule

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarViewDay
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Room
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzupocket.app.core.ScheduleText
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.CoursePalettePreset
import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session
import com.zzupocket.app.ui.components.EmptyStateCard
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.bouncyClickable
import com.zzupocket.app.ui.nav.DOCK_CLEARANCE
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val HEADER_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")

/**
 * 极简参考风课表顶栏：
 * - 左：大字「第 X 周 周 Y」（点击速选周次）+ 下方 `YYYY/MM/DD`（非本周带微胶囊标记）
 * - 右：4 个清爽图标（+ 添加日程 / 导入同步 / 导出 / ··· 更多菜单）
 */
@Composable
internal fun ScheduleReferenceHeader(
    week: Int?,
    today: LocalDate,
    isActualWeek: Boolean,
    semesterName: String?,
    gradMode: Boolean,
    hasReschedules: Boolean,
    dayFlowMode: Boolean,
    labelShadow: Shadow?,
    onPickWeek: () -> Unit,
    onAddPlan: () -> Unit,
    onSync: () -> Unit,
    onExport: () -> Unit,
    onOpenReschedule: () -> Unit,
    onToggleDayFlow: () -> Unit,
    onPickSemester: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val weekdayText = remember(today) { ScheduleText.weekdayName(today.dayOfWeek.value) }
    val dateText = remember(today) { HEADER_DATE_FMT.format(today) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .bouncyClickable(pressedScale = 0.98f, onClick = onPickWeek)
                .padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (week != null) "第${week}周  $weekdayText" else (semesterName ?: "课程表"),
                    style = MaterialTheme.typography.headlineSmall.copy(shadow = labelShadow).tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (week != null && !isActualWeek) {
                    StatusPill(text = "非本周")
                }
            }
            Text(
                text = buildString {
                    append(dateText)
                    if (!semesterName.isNullOrBlank()) {
                        append(" · ")
                        append(semesterName)
                    }
                },
                style = MaterialTheme.typography.labelSmall.copy(shadow = labelShadow).tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!gradMode) {
            IconButton(onClick = onAddPlan) {
                Icon(Icons.Rounded.Add, contentDescription = "添加日程")
            }
        }
        IconButton(onClick = onSync) {
            Icon(Icons.Rounded.Download, contentDescription = "导入或刷新课表")
        }
        IconButton(onClick = onExport) {
            Icon(Icons.Rounded.IosShare, contentDescription = "导出课表")
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Box {
                    Icon(Icons.Rounded.MoreHoriz, contentDescription = "更多课表操作")
                    if (hasReschedules) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(if (dayFlowMode) "切换为周网格视图" else "切换为单日视图") },
                    leadingIcon = {
                        Icon(
                            if (dayFlowMode) Icons.Rounded.CalendarViewWeek else Icons.Rounded.CalendarViewDay,
                            contentDescription = null,
                        )
                    },
                    onClick = { menuExpanded = false; onToggleDayFlow() },
                )
                if (!gradMode) {
                    DropdownMenuItem(
                        text = { Text("调课管理") },
                        leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                        onClick = { menuExpanded = false; onOpenReschedule() },
                    )
                    DropdownMenuItem(
                        text = { Text("切换学期") },
                        leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null) },
                        onClick = { menuExpanded = false; onPickSemester() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("课表外观、背景与作息设置") },
                    leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    onClick = { menuExpanded = false; onOpenDisplaySettings() },
                )
            }
        }
    }
}

/**
 * 右边缘悬浮耳标（参考图右侧竖排浮标）：滑离本周时丝滑弹出，点一下立刻回弹到本周。
 */
@Composable
internal fun BackToCurrentWeekTab(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val bg = when (style) {
        AppVisualStyle.TACTILE -> if (dark) TactileColors.AccentOrange else TactileColors.MatteObsidian
        AppVisualStyle.FLUID -> MaterialTheme.colorScheme.primary
        AppVisualStyle.EDITORIAL -> MaterialTheme.colorScheme.onSurface
    }
    val fg = when (style) {
        AppVisualStyle.TACTILE -> Color.White
        AppVisualStyle.FLUID -> MaterialTheme.colorScheme.onPrimary
        AppVisualStyle.EDITORIAL -> MaterialTheme.colorScheme.background
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
            color = bg.copy(alpha = 0.94f),
            contentColor = fg,
            shadowElevation = 4.dp,
            modifier = Modifier.bouncyClickable(pressedScale = 0.94f, onClick = onClick),
        ) {
            Text(
                text = "回\n到\n本\n周",
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 12.dp),
            )
        }
    }
}

/**
 * 单日沉浸流视图：顶部 7 天切换胶囊 + 当天大卡片课程流，适合快速浏览老师与完整教室信息。
 */
@Composable
internal fun ScheduleDayFlowView(
    sessions: List<Session>,
    periods: List<Period>,
    weekMonday: LocalDate?,
    today: LocalDate,
    dayCount: Int,
    palettePreset: CoursePalettePreset = CoursePalettePreset.STYLE_DEFAULT,
    onSessionClick: (Session) -> Unit,
) {
    val initialDay = remember(weekMonday, today, dayCount) {
        today.dayOfWeek.value.coerceIn(1, dayCount)
    }
    var selectedDay by rememberSaveable(weekMonday) { mutableIntStateOf(initialDay) }
    val daySessions = remember(sessions, selectedDay) {
        sessions.filter { it.weekday == selectedDay }.sortedBy { it.startUnit }
    }
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (d in 1..dayCount) {
                val date = weekMonday?.plusDays((d - 1).toLong())
                val selected = d == selectedDay
                val isToday = date == today
                val pillBg = when {
                    selected && style == AppVisualStyle.TACTILE -> TactileColors.AccentOrange
                    selected -> MaterialTheme.colorScheme.primary
                    isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else -> Color.Transparent
                }
                val pillFg = when {
                    selected && style == AppVisualStyle.TACTILE -> Color.White
                    selected -> MaterialTheme.colorScheme.onPrimary
                    isToday -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(pillBg)
                        .bouncyClickable(pressedScale = 0.95f) { selectedDay = d }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = ScheduleText.weekdayName(d).removePrefix("周"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                        color = pillFg,
                    )
                    if (date != null) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = pillFg.copy(alpha = if (selected) 0.95f else 0.78f),
                        )
                    }
                }
            }
        }

        if (daySessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.CalendarViewDay,
                    title = "${ScheduleText.weekdayName(selectedDay)}没有排课",
                    description = "点上方其他星期切换，或右上角「+」添加自定义日程。",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = DOCK_CLEARANCE + 18.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(daySessions, key = { it.id }) { session ->
                    val startP = periods.firstOrNull { it.indexNo == session.startUnit }
                    val endP = periods.firstOrNull { it.indexNo == session.endUnit }
                    val timeRange = listOfNotNull(
                        startP?.startText ?: session.startTime,
                        endP?.endText ?: session.endTime,
                    ).takeIf { it.size == 2 }?.joinToString(" – ") ?: "第 ${session.startUnit}-${session.endUnit} 节"
                    val accent = parseCourseColorArgb(session.color)
                        ?.let { customCourseColors(it, dark).first }
                        ?: resolvePaletteCourseColors(session.courseCode, style, palettePreset, dark).first

                    GlassCard(
                        onClick = { onSessionClick(session) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(54.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = session.courseName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    StatusPill(text = "${session.startUnit}-${session.endUnit}节")
                                }
                                Text(
                                    text = timeRange,
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    session.teacherName?.takeIf { it.isNotBlank() }?.let { teacher ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Icon(
                                                Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(teacher, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    ScheduleText.tidyPlace(session.roomText ?: session.campusText)?.let { room ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Icon(
                                                Icons.Rounded.Room,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = room,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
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

/**
 * 按三套视觉风格与深浅色返回课程块的 `(背景色, 主文字色, 副文字色)`，兼顾高对比与高级感（12 色防撞色）。
 */
internal fun styleCourseColors(
    courseCode: String,
    style: AppVisualStyle,
    dark: Boolean,
): Triple<Color, Color, Color> {
    val idx = (courseCode.hashCode() and 0x7fffffff) % 12
    return when (style) {
        AppVisualStyle.TACTILE -> {
            // 硬件原子：鲜明而克制的现代工业色块（12 色扩展，去廉价荧光感）
            val lightBgs = listOf(
                Color(0xFFE84A69), // 珊瑚红
                Color(0xFF2CB589), // 翡翠青
                Color(0xFF3E7BFA), // 钴蓝
                Color(0xFFF08A24), // 琥珀橙
                Color(0xFF7B61FF), // 鸢尾紫
                Color(0xFF0E9AA7), // 深海蓝青
                Color(0xFFD95B43), // 砖橘
                Color(0xFF567D46), // 橄榄绿
                Color(0xFFD8437F), // 浆果玫红
                Color(0xFF0288D1), // 晴空蓝
                Color(0xFF9C51B6), // 丁香紫
                Color(0xFFA16B47), // 焦糖棕
            )
            val darkBgs = listOf(
                Color(0xFF542234),
                Color(0xFF1A4539),
                Color(0xFF1F3861),
                Color(0xFF523519),
                Color(0xFF362A5E),
                Color(0xFF16414A),
                Color(0xFF4F2B24),
                Color(0xFF2A4225),
                Color(0xFF542038),
                Color(0xFF173D59),
                Color(0xFF42254F),
                Color(0xFF4A3323),
            )
            if (dark) {
                Triple(darkBgs[idx], Color(0xFFF4F6FA), Color(0xFFC9D0DC))
            } else {
                Triple(lightBgs[idx], Color.White, Color.White.copy(alpha = 0.88f))
            }
        }

        AppVisualStyle.FLUID -> {
            val lightBgs = listOf(
                Color(0xFFDCEEFB),
                Color(0xFFD7F3E8),
                Color(0xFFE7E2FC),
                Color(0xFFFDE6DC),
                Color(0xFFD9F0F4),
                Color(0xFFF9E4EF),
                Color(0xFFF7EED2),
                Color(0xFFE2F1DB),
                Color(0xFFFFDCE5),
                Color(0xFFDCE5FF),
                Color(0xFFD5F2EA),
                Color(0xFFF2E2FA),
            )
            val darkBgs = listOf(
                Color(0xFF1B344C),
                Color(0xFF173B33),
                Color(0xFF2B274D),
                Color(0xFF4A2B24),
                Color(0xFF173A45),
                Color(0xFF462439),
                Color(0xFF42381E),
                Color(0xFF233B25),
                Color(0xFF4A2332),
                Color(0xFF222E52),
                Color(0xFF163D38),
                Color(0xFF3B244A),
            )
            if (dark) {
                Triple(darkBgs[idx].copy(alpha = 0.86f), Color(0xFFF0F4FA), Color(0xFFB7C5D8))
            } else {
                Triple(lightBgs[idx].copy(alpha = 0.92f), Color(0xFF182230), Color(0xFF475569))
            }
        }

        AppVisualStyle.EDITORIAL -> {
            // 瑞士极简：莫兰迪纸感低饱和色块 + 锐利墨黑文字
            val lightBgs = listOf(
                Color(0xFFE8E6DF),
                Color(0xFFDDE5EE),
                Color(0xFFEBE0D1),
                Color(0xFFDAE5DC),
                Color(0xFFE4DFE9),
                Color(0xFFEBE0E2),
                Color(0xFFDEE6E6),
                Color(0xFFE7E8DA),
                Color(0xFFEBDCD8),
                Color(0xFFD9E1EA),
                Color(0xFFDFEAE3),
                Color(0xFFE8DFEA),
            )
            val darkBgs = listOf(
                Color(0xFF252420),
                Color(0xFF1D242E),
                Color(0xFF2A241D),
                Color(0xFF1D2720),
                Color(0xFF24202B),
                Color(0xFF2A2023),
                Color(0xFF1C2627),
                Color(0xFF24261E),
                Color(0xFF2C2220),
                Color(0xFF1E232C),
                Color(0xFF1D2823),
                Color(0xFF28202B),
            )
            if (dark) {
                Triple(darkBgs[idx], Color(0xFFECEEF2), Color(0xFFA7B0BE))
            } else {
                Triple(lightBgs[idx], Color(0xFF181B22), Color(0xFF525866))
            }
        }
    }
}
