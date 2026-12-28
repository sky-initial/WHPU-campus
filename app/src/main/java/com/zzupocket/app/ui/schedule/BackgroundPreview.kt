package com.zzupocket.app.ui.schedule

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zzupocket.app.data.prefs.BackgroundScrimTone
import com.zzupocket.app.data.prefs.BlockBorder
import com.zzupocket.app.data.prefs.CourseColorMode
import com.zzupocket.app.data.prefs.CourseTextMode
import com.zzupocket.app.data.prefs.DarkMode
import com.zzupocket.app.data.prefs.UiPrefs
import com.zzupocket.app.ui.theme.LocalVisualStyle
import kotlin.math.roundToInt

data class PreviewCourseBlock(
    val title: String,
    val room: String,
    val weekday: Int,
    val startUnit: Int,
    val endUnit: Int,
    val colorKey: String,
    val customColor: String? = null,
    val bgImage: String? = null,
    val bgScrim: Float? = null,
)

internal val DEFAULT_PREVIEW_BLOCKS = listOf(
    PreviewCourseBlock("高等数学", "金银湖 教201", weekday = 1, startUnit = 1, endUnit = 2, colorKey = "MATH"),
    PreviewCourseBlock("大学英语", "金银湖 教305", weekday = 2, startUnit = 3, endUnit = 4, colorKey = "ENG"),
    PreviewCourseBlock("程序设计基础", "计算机楼 402", weekday = 3, startUnit = 1, endUnit = 2, colorKey = "CS"),
    PreviewCourseBlock("线性代数", "金银湖 教108", weekday = 4, startUnit = 5, endUnit = 6, colorKey = "ALG"),
    PreviewCourseBlock("形势与政策", "报告厅", weekday = 5, startUnit = 3, endUnit = 4, colorKey = "POL"),
    PreviewCourseBlock("大学物理", "金银湖 教204", weekday = 1, startUnit = 5, endUnit = 6, colorKey = "PHY"),
)

/**
 * 设置页内嵌实时预览卡：直接叠加 [WallpaperLayers]、示例课程块和底部胶囊导航栏。
 * 拖动下方滑块时即时反映浓淡、模糊、底色浓度与导航栏透明效果，点击可进入全屏调节。
 */
@Composable
fun ScheduleBackgroundPreviewCard(
    image: ImageBitmap,
    prefs: UiPrefs,
    blocks: List<PreviewCourseBlock>,
    onOpenFullScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeBlocks = remember(blocks) { blocks.ifEmpty { DEFAULT_PREVIEW_BLOCKS } }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(248.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onOpenFullScreen),
    ) {
        WallpaperLayers(image = image, prefs = prefs)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "实时预览 · 第 1 周",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            Icons.Filled.Fullscreen,
                            contentDescription = "全屏预览调节",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "全屏调节",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            PreviewScheduleGrid(
                prefs = prefs,
                blocks = activeBlocks,
                maxUnits = 6,
                unitHeightDp = 24f,
                compact = true,
                modifier = Modifier.weight(1f),
            )

            Spacer(Modifier.height(6.dp))

            PreviewDockBar(transparentBar = prefs.wallpaperNavBar, compact = true)
        }
    }
}

/**
 * 全屏实时背景预览与调节弹窗：铺满整屏展示真实课表背景层 + 底部可折叠调节面板。
 */
@Composable
fun FullScreenBackgroundPreviewDialog(
    image: ImageBitmap,
    prefs: UiPrefs,
    blocks: List<PreviewCourseBlock>,
    onOpacityChange: (Float) -> Unit,
    onBlurChange: (Float) -> Unit,
    onScrimChange: (Float) -> Unit,
    onScrimToneChange: (BackgroundScrimTone) -> Unit = {},
    onBlockOpacityChange: (Float?) -> Unit = {},
    onNavBarTransparentChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val activeBlocks = remember(blocks) { blocks.ifEmpty { DEFAULT_PREVIEW_BLOCKS } }
    var panelExpanded by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            WallpaperLayers(image = image, prefs = prefs)

            // 模拟完整课表页面布局（顶栏 + 周课表网格）
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "关闭预览",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "全屏课表背景预览",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "拖动下方滑块即时查看文字清晰度与透明导航栏",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(onClick = onDismiss) {
                        Text("完成")
                    }
                }

                PreviewScheduleGrid(
                    prefs = prefs,
                    blocks = activeBlocks,
                    maxUnits = 10,
                    unitHeightDp = 42f,
                    compact = false,
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                )

                Spacer(Modifier.height(if (panelExpanded) 248.dp else 132.dp))
            }

            // 底部悬浮调节面板 + 模拟底部胶囊导航栏
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { panelExpanded = !panelExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (panelExpanded) "调节背景参数（点此收起看全屏）" else "展开背景调节滑块",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                if (panelExpanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }

                        AnimatedVisibility(visible = panelExpanded) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                CompactSliderRow(
                                    label = "壁纸浓淡",
                                    display = "${(prefs.backgroundOpacity * 100).roundToInt()}%",
                                    value = prefs.backgroundOpacity,
                                    range = 0.15f..0.95f,
                                    onChange = onOpacityChange,
                                )
                                CompactSliderRow(
                                    label = "模糊",
                                    display = if (prefs.backgroundBlur < 0.5f) "清晰" else "${prefs.backgroundBlur.roundToInt()}",
                                    value = prefs.backgroundBlur,
                                    range = 0f..20f,
                                    onChange = onBlurChange,
                                )
                                CompactSliderRow(
                                    label = "底色遮罩",
                                    display = "${(prefs.backgroundScrim * 100).roundToInt()}%",
                                    value = prefs.backgroundScrim,
                                    range = 0f..0.9f,
                                    onChange = onScrimChange,
                                )
                                val effectiveBlockAlpha = prefs.effectiveCourseBlockOpacity(hasWallpaper = true)
                                CompactSliderRow(
                                    label = "格子浓度",
                                    display = "${(effectiveBlockAlpha * 100).roundToInt()}%",
                                    value = effectiveBlockAlpha,
                                    range = 0.35f..1f,
                                    onChange = { onBlockOpacityChange(it) },
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "遮罩色调",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.width(58.dp),
                                    )
                                    BackgroundScrimTone.entries.forEach { tone ->
                                        FilterChip(
                                            selected = prefs.backgroundScrimTone == tone,
                                            onClick = { onScrimToneChange(tone) },
                                            label = { Text(tone.label, fontSize = 11.sp) },
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "底部导航栏一起透明",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = prefs.wallpaperNavBar,
                                        onCheckedChange = onNavBarTransparentChange,
                                    )
                                }
                            }
                        }
                    }
                }

                Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    PreviewDockBar(transparentBar = prefs.wallpaperNavBar, compact = false)
                }
            }
        }
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    display: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(58.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = display,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(38.dp),
        )
    }
}

@Composable
private fun PreviewScheduleGrid(
    prefs: UiPrefs,
    blocks: List<PreviewCourseBlock>,
    maxUnits: Int,
    unitHeightDp: Float,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val style = LocalVisualStyle.current
    val dayCount = if (prefs.showWeekend) 7 else 5
    val dayLabels = listOf("一", "二", "三", "四", "五", "六", "日").take(dayCount)
    val dark = when (prefs.darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val cellHeight = unitHeightDp.dp
    val gridHeight = cellHeight * maxUnits
    val unitColWidth = if (compact) 18.dp else 28.dp
    val blockOpacity = prefs.effectiveCourseBlockOpacity(hasWallpaper = true)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(unitColWidth))
            dayLabels.forEach { label ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (compact) label else "周$label",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = if (compact) 9.sp else 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(modifier = Modifier.fillMaxWidth().height(gridHeight)) {
            Column(modifier = Modifier.width(unitColWidth).fillMaxHeight()) {
                for (u in 1..maxUnits) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(cellHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$u",
                            fontSize = if (compact) 8.sp else 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            for (day in 1..dayCount) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    blocks.filter { it.weekday == day && it.startUnit <= maxUnits }.forEach { block ->
                        val start = block.startUnit.coerceIn(1, maxUnits)
                        val end = block.endUnit.coerceIn(start, maxUnits)
                        val top = cellHeight * (start - 1)
                        val height = cellHeight * (end - start + 1)
                        val customArgb = parseCourseColorArgb(block.customColor)
                        val (rawBg, rawTitleFg, _) = when {
                            customArgb != null -> customCourseColors(customArgb, dark)
                            prefs.colorMode == CourseColorMode.SINGLE -> Triple(
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.onSecondaryContainer,
                                MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            else -> resolvePaletteCourseColors(block.colorKey, style, prefs.coursePalettePreset, dark)
                        }
                        val blockBitmap = rememberCourseBlockImage(context, block.bgImage)
                        val hasImg = blockBitmap != null
                        val titleColor = if (hasImg) Color.White else rawTitleFg
                        val textShadow = if (hasImg || blockOpacity < 0.78f) {
                            courseBlockTextShadow(titleColor, strong = hasImg)
                        } else {
                            null
                        }
                        val corner = RoundedCornerShape(if (compact) 5.dp else 8.dp)
                        val borderMod = when (prefs.blockBorder) {
                            BlockBorder.NONE -> Modifier
                            BlockBorder.SOLID, BlockBorder.DASHED ->
                                Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, corner)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 1.5.dp)
                                .padding(top = top + 1.dp)
                                .height((height - 2.dp).coerceAtLeast(12.dp))
                                .clip(corner)
                                .background(rawBg.copy(alpha = (rawBg.alpha * blockOpacity).coerceIn(0.32f, 1f)))
                                .then(borderMod),
                        ) {
                            if (blockBitmap != null) {
                                Image(
                                    bitmap = blockBitmap,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alpha = blockOpacity.coerceIn(0.45f, 1f),
                                    modifier = Modifier.fillMaxSize(),
                                )
                                val scrim = (block.bgScrim ?: DEFAULT_COURSE_BG_SCRIM)
                                    .coerceIn(MIN_COURSE_BG_SCRIM, MAX_COURSE_BG_SCRIM)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = scrim)),
                                )
                            }
                            val showRoom = prefs.courseTextMode != CourseTextMode.NAME && block.room.isNotBlank()
                            val text = if (showRoom && !compact) "${block.title}\n@${block.room}" else block.title
                            Text(
                                text = text,
                                fontSize = if (compact) 8.sp else 10.sp,
                                lineHeight = if (compact) 10.sp else 12.sp,
                                color = titleColor,
                                style = LocalTextStyle.current.copy(shadow = textShadow),
                                maxLines = if (compact) 2 else 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewDockBar(transparentBar: Boolean, compact: Boolean) {
    val dockAlpha = if (transparentBar) 0.35f else 0.5f
    val height = if (compact) 30.dp else 52.dp
    val iconSize = if (compact) 14.dp else 22.dp
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = dockAlpha),
        border = BorderStroke(
            0.5.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.25f),
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                ),
            ),
        ),
        modifier = Modifier.fillMaxWidth().height(height),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icons = listOf(Icons.Filled.Today, Icons.Filled.CalendarMonth, Icons.Filled.Timer, Icons.Filled.Apps)
            icons.forEachIndexed { idx, icon ->
                val selected = idx == 1
                Box(
                    modifier = Modifier
                        .size(if (compact) 22.dp else 36.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                            else Color.Transparent,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        }
    }
}
