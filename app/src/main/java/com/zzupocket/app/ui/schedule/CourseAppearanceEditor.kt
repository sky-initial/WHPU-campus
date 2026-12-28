package com.zzupocket.app.ui.schedule

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.zzupocket.app.core.ScheduleText
import com.zzupocket.app.data.prefs.CoursePalettePreset
import com.zzupocket.app.domain.Course
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.tabular
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 24 色精选调色板 + HSL 自由调色滑块（导入课程与自建日程共用）。
 * [selectedArgb] 为 null 时表示「跟随自动配色」（仅导入课场景允许 null）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourseColorPickerSection(
    selectedArgb: Long?,
    allowAuto: Boolean,
    onSelectArgb: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val initialHsl = remember(selectedArgb) {
        rgbToHsl(selectedArgb ?: COURSE_COLOR_SWATCHES.first().argb)
    }
    var showHsl by remember { mutableStateOf(false) }
    var hue by remember { mutableFloatStateOf(initialHsl.first) }
    var sat by remember { mutableFloatStateOf(initialHsl.second.coerceIn(0.15f, 1f)) }
    var light by remember { mutableFloatStateOf(initialHsl.third.coerceIn(0.22f, 0.86f)) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "格子颜色",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selectedArgb != null) {
                    Text(
                        text = formatHexRgb(selectedArgb),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (allowAuto) {
                    Text(
                        text = "自动配色",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (showHsl) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            if (!showHsl) {
                                val base = rgbToHsl(selectedArgb ?: COURSE_COLOR_SWATCHES.first().argb)
                                hue = base.first
                                sat = base.second.coerceIn(0.12f, 1f)
                                light = base.third.coerceIn(0.20f, 0.88f)
                            }
                            showHsl = !showHsl
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = if (showHsl) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = if (showHsl) "收起调色" else "自由调色",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (showHsl) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }

        // 24 色精选色块网格
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (allowAuto) {
                val isAuto = selectedArgb == null
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.sweepGradient(
                                listOf(
                                    Color(0xFFE84A69),
                                    Color(0xFFF08A24),
                                    Color(0xFF2CB589),
                                    Color(0xFF3E7BFA),
                                    Color(0xFF7B61FF),
                                    Color(0xFFE84A69),
                                ),
                            ),
                        )
                        .border(
                            width = if (isAuto) 2.2.dp else 0.8.dp,
                            color = if (isAuto) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape,
                        )
                        .clickable { onSelectArgb(null) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "自",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            COURSE_COLOR_SWATCHES.forEach { swatch ->
                val selected = selectedArgb != null && (selectedArgb and 0xFFFFFFL) == (swatch.argb and 0xFFFFFFL)
                val checkTint = contentColorsForBackground(swatch.argb).first
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(swatch.argb))
                        .then(
                            if (selected) {
                                Modifier.border(2.2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            } else {
                                Modifier.border(0.6.dp, Color.Black.copy(alpha = 0.12f), CircleShape)
                            },
                        )
                        .clickable {
                            val hsl = rgbToHsl(swatch.argb)
                            hue = hsl.first
                            sat = hsl.second
                            light = hsl.third
                            onSelectArgb(swatch.argb)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = swatch.label,
                            tint = checkTint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // HSL 自由调色面板
        AnimatedVisibility(visible = showHsl) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // 彩虹色相参考条
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFFFF3B30),
                                        Color(0xFFFF9500),
                                        Color(0xFFFFCC00),
                                        Color(0xFF34C759),
                                        Color(0xFF00C7BE),
                                        Color(0xFF007AFF),
                                        Color(0xFF5856D6),
                                        Color(0xFFAF52DE),
                                        Color(0xFFFF2D55),
                                        Color(0xFFFF3B30),
                                    ),
                                ),
                            ),
                    )
                    HslSliderRow(
                        label = "色相",
                        valueText = "${hue.roundToInt()}°",
                        value = hue,
                        range = 0f..360f,
                        onChange = {
                            hue = it
                            onSelectArgb(hslToArgb(hue, sat, light))
                        },
                    )
                    HslSliderRow(
                        label = "饱和",
                        valueText = "${(sat * 100).roundToInt()}%",
                        value = sat,
                        range = 0.05f..1f,
                        onChange = {
                            sat = it
                            onSelectArgb(hslToArgb(hue, sat, light))
                        },
                    )
                    HslSliderRow(
                        label = "亮度",
                        valueText = "${(light * 100).roundToInt()}%",
                        value = light,
                        range = 0.18f..0.88f,
                        onChange = {
                            light = it
                            onSelectArgb(hslToArgb(hue, sat, light))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HslSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp),
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(36.dp),
        )
    }
}

/**
 * 单门课格子背景图 + 遮罩浓度调节面板（层级 B）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourseBgImageSection(
    courseKey: String,
    bgImageFile: String?,
    bgScrim: Float,
    onBgImagePicked: (String) -> Unit,
    onBgScrimChange: (Float) -> Unit,
    onClearBgImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        importError = null
        scope.launch {
            val saved = CourseBlockImageStore.saveFromUri(context, uri, courseKey)
            importing = false
            if (saved != null) {
                onBgImagePicked(saved)
            } else {
                importError = "图片读取失败，请换一张再试。"
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "格子背景图（可选）",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "给这门课的格子铺一张图片，并自动叠暗色遮罩保证课名和地点清晰凸显。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                enabled = !importing,
                onClick = {
                    pickImage.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
            ) {
                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        importing -> "处理中…"
                        bgImageFile != null -> "更换图片"
                        else -> "选择背景图"
                    },
                )
            }
            if (bgImageFile != null) {
                TextButton(onClick = onClearBgImage) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("移除图片", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        importError?.let {
            Text(text = it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        if (bgImageFile != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "遮罩浓度",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = bgScrim.coerceIn(MIN_COURSE_BG_SCRIM, MAX_COURSE_BG_SCRIM),
                    onValueChange = onBgScrimChange,
                    valueRange = MIN_COURSE_BG_SCRIM..MAX_COURSE_BG_SCRIM,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${(bgScrim * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(36.dp),
                )
            }
        }
    }
}

/** 仿真单格预览卡片：实时呈现当前选中的颜色 / 背景图 / 遮罩 / 文字凸显效果。 */
@Composable
fun CourseBlockAppearancePreview(
    courseName: String,
    teacher: String?,
    room: String?,
    previewBgColor: Color,
    previewTitleFg: Color,
    previewSubFg: Color,
    bgImage: ImageBitmap?,
    bgScrim: Float,
    modifier: Modifier = Modifier,
) {
    val corner = RoundedCornerShape(12.dp)
    val hasImage = bgImage != null
    val titleColor = if (hasImage) Color.White else previewTitleFg
    val subColor = if (hasImage) Color.White.copy(alpha = 0.9f) else previewSubFg
    val shadow = if (hasImage) courseBlockTextShadow(Color.White, strong = true) else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(126.dp)
                .height(112.dp)
                .clip(corner)
                .background(previewBgColor)
                .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), corner),
        ) {
            if (bgImage != null) {
                Image(
                    bitmap = bgImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                val scrim = bgScrim.coerceIn(MIN_COURSE_BG_SCRIM, MAX_COURSE_BG_SCRIM)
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = courseName.ifBlank { "课程名称预览" },
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium.copy(shadow = shadow),
                )
                teacher?.takeIf { it.isNotBlank() }?.let { t ->
                    Text(
                        text = t,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        color = subColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    )
                }
                room?.takeIf { it.isNotBlank() }?.let { r ->
                    Text(
                        text = "@$r",
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        color = subColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    )
                }
            }
        }
    }
}

/**
 * 导入课程的「外观与配色」编辑弹窗：支持 24 色预设、HSL 自由调色、单格背景图与遮罩调节。
 */
@Composable
fun CourseAppearanceDialog(
    course: Course,
    palettePreset: CoursePalettePreset,
    initialColor: String?,
    initialBgImage: String?,
    initialBgScrim: Float?,
    onDismiss: () -> Unit,
    onSave: (colorHex: String?, bgImage: String?, bgScrim: Float?) -> Unit,
) {
    val context = LocalContext.current
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current

    var selectedArgb by remember(course, initialColor) {
        mutableStateOf(parseCourseColorArgb(initialColor))
    }
    var bgImageFile by remember(course, initialBgImage) { mutableStateOf(initialBgImage) }
    var bgScrim by remember(course, initialBgScrim) {
        mutableFloatStateOf(initialBgScrim ?: DEFAULT_COURSE_BG_SCRIM)
    }
    // 跟踪本次弹窗临时新建但最终未保存的图片文件，取消时及时清理
    val tempFiles = remember(course) { mutableListOf<String>() }

    val (defaultBg, defaultTitle, defaultSub) = remember(course.code, style, palettePreset, dark) {
        resolvePaletteCourseColors(course.code, style, palettePreset, dark)
    }
    val (previewBg, previewTitle, previewSub) = remember(selectedArgb, defaultBg, defaultTitle, defaultSub, dark) {
        selectedArgb?.let { customCourseColors(it, dark) } ?: Triple(defaultBg, defaultTitle, defaultSub)
    }
    val previewBitmap = rememberCourseBlockImage(context, bgImageFile)
    val sampleRoom = remember(course) {
        course.roomTexts.firstOrNull()?.let { ScheduleText.tidyPlace(it) }
    }
    val sampleTeacher = remember(course) { course.teachers.firstOrNull() }

    fun cleanupUnsaved(keep: String?) {
        tempFiles.filter { it != keep && it != initialBgImage }.forEach {
            CourseBlockImageStore.delete(context, it)
        }
    }

    AlertDialog(
        onDismissRequest = {
            cleanupUnsaved(keep = null)
            onDismiss()
        },
        icon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
        title = { Text("课程外观与配色") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "仅作用于本机显示，刷新学校课表不会覆盖。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                CourseBlockAppearancePreview(
                    courseName = course.nameZh,
                    teacher = sampleTeacher,
                    room = sampleRoom,
                    previewBgColor = previewBg,
                    previewTitleFg = previewTitle,
                    previewSubFg = previewSub,
                    bgImage = previewBitmap,
                    bgScrim = bgScrim,
                )

                CourseColorPickerSection(
                    selectedArgb = selectedArgb,
                    allowAuto = true,
                    onSelectArgb = { selectedArgb = it },
                )

                CourseBgImageSection(
                    courseKey = course.key,
                    bgImageFile = bgImageFile,
                    bgScrim = bgScrim,
                    onBgImagePicked = { file ->
                        tempFiles.add(file)
                        bgImageFile = file
                    },
                    onBgScrimChange = { bgScrim = it },
                    onClearBgImage = { bgImageFile = null },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    cleanupUnsaved(keep = bgImageFile)
                    val hex = selectedArgb?.let { formatHexRgb(it) }
                    onSave(hex, bgImageFile, if (bgImageFile != null) bgScrim else null)
                },
            ) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (selectedArgb != null || bgImageFile != null) {
                    TextButton(
                        onClick = {
                            selectedArgb = null
                            bgImageFile = null
                            bgScrim = DEFAULT_COURSE_BG_SCRIM
                        },
                    ) { Text("恢复默认") }
                }
                TextButton(
                    onClick = {
                        cleanupUnsaved(keep = null)
                        onDismiss()
                    },
                ) { Text("取消") }
            }
        },
    )
}
