package com.zzupocket.app.ui.schedule

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.CoursePalettePreset
import com.zzupocket.app.domain.PlanColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** 单门课程可选的精选色块预设（导入课与自建日程共用）。 */
data class CourseColorSwatch(
    val id: String,
    val label: String,
    val argb: Long,
)

/** 24 色精选多彩调色板，覆盖暖色、清新绿青、蓝紫、莫兰迪与中性高级色。 */
val COURSE_COLOR_SWATCHES: List<CourseColorSwatch> = listOf(
    CourseColorSwatch("coral", "珊瑚红", 0xFFE84A69),
    CourseColorSwatch("crimson", "绯红", 0xFFD93848),
    CourseColorSwatch("sakura", "樱花粉", 0xFFF06292),
    CourseColorSwatch("peach", "蜜桃粉", 0xFFFF8A80),
    CourseColorSwatch("tangerine", "暖橘橙", 0xFFF08A24),
    CourseColorSwatch("amber", "琥珀黄", 0xFFF5A623),
    CourseColorSwatch("butter", "奶油黄", 0xFFFFCA28),
    CourseColorSwatch("lime", "柠檬绿", 0xFF9CCC65),
    CourseColorSwatch("emerald", "翡翠青", 0xFF2CB589),
    CourseColorSwatch("mint", "薄荷绿", 0xFF26A69A),
    CourseColorSwatch("forest", "森系绿", 0xFF43A047),
    CourseColorSwatch("olive", "橄榄绿", 0xFF688A47),
    CourseColorSwatch("cyan", "湖水青", 0xFF00ACC1),
    CourseColorSwatch("sky", "天空蓝", 0xFF29B6F6),
    CourseColorSwatch("cobalt", "钴蓝", 0xFF3E7BFA),
    CourseColorSwatch("indigo", "靛蓝", 0xFF3F51B5),
    CourseColorSwatch("iris", "鸢尾紫", 0xFF7B61FF),
    CourseColorSwatch("lilac", "丁香紫", 0xFFAB47BC),
    CourseColorSwatch("plum", "梅子紫", 0xFF8E24AA),
    CourseColorSwatch("berry", "浆果红", 0xFFC2185B),
    CourseColorSwatch("caramel", "焦糖棕", 0xFFA16B47),
    CourseColorSwatch("terracotta", "砖橘", 0xFFD45D44),
    CourseColorSwatch("slate_blue", "雾霾蓝", 0xFF5C7FA3),
    CourseColorSwatch("graphite", "石墨灰", 0xFF546E7A),
)

const val DEFAULT_COURSE_BG_SCRIM: Float = 0.52f
const val MIN_COURSE_BG_SCRIM: Float = 0.25f
const val MAX_COURSE_BG_SCRIM: Float = 0.85f

/**
 * 解析颜色字符串为 0xFFRRGGBB 长整型。
 * 兼容：
 * - `#RRGGBB` / `#AARRGGBB`
 * - 旧版 [PlanColor] 枚举名（如 `"BLUE"`、`"RED"`）
 * - [COURSE_COLOR_SWATCHES] 的 id（如 `"coral"`）
 */
fun parseCourseColorArgb(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (text.startsWith("#")) {
        val hex = text.removePrefix("#")
        val parsed = hex.toLongOrNull(16) ?: return null
        return when (hex.length) {
            6 -> 0xFF000000L or parsed
            8 -> 0xFF000000L or (parsed and 0x00FFFFFFL)
            else -> null
        }
    }
    PlanColor.of(text)?.let { return it.argb }
    COURSE_COLOR_SWATCHES.firstOrNull { it.id.equals(text, ignoreCase = true) }?.let { return it.argb }
    return null
}

/** 格式化为标准 `#RRGGBB` 大写十六进制字符串。 */
fun formatHexRgb(argb: Long): String =
    String.format(Locale.US, "#%06X", argb and 0xFFFFFFL)

/** `0xFFRRGGBB` → `(hue 0..360, sat 0..1, light 0..1)`。 */
fun rgbToHsl(argb: Long): Triple<Float, Float, Float> {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val l = (maxC + minC) / 2f
    val d = maxC - minC
    if (d < 1e-5f) return Triple(0f, 0f, l)
    val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
    val h = when (maxC) {
        r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
        g -> ((b - r) / d + 2f) * 60f
        else -> ((r - g) / d + 4f) * 60f
    }
    return Triple(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

/** `(hue 0..360, sat 0..1, light 0..1)` → `0xFFRRGGBB`。 */
fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Long {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
    return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
}

/** WCAG 2.1 sRGB 相对亮度（0.0 = 纯黑，1.0 = 纯白）。 */
fun relativeLuminance(argb: Long): Double {
    fun channel(c: Long): Double {
        val v = (c and 0xFF) / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    val r = channel(argb shr 16)
    val g = channel(argb shr 8)
    val b = channel(argb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** 根据背景色相对亮度自动返回高对比度 `(主文字色, 副文字色)`。 */
fun contentColorsForBackground(bgArgb: Long): Pair<Color, Color> {
    val lum = relativeLuminance(bgArgb)
    return if (lum >= 0.42) {
        Color(0xFF141923) to Color(0xFF2E3848).copy(alpha = 0.88f)
    } else {
        Color.White to Color.White.copy(alpha = 0.88f)
    }
}

/**
 * 将用户自定义颜色适配到当前深浅色模式并返回 `(背景色, 主文字色, 副文字色)`。
 * 深色模式下若用户选的是极高明度浅色，仅轻微柔化 12% 防刺眼，最大程度保留用户所选原色。
 */
fun customCourseColors(argb: Long, dark: Boolean): Triple<Color, Color, Color> {
    val raw = Color(argb)
    val bg = if (dark && relativeLuminance(argb) > 0.62) {
        lerp(raw, Color(0xFF1A1E28), 0.14f)
    } else {
        raw
    }
    val effectiveArgb = colorToArgbLong(bg)
    val (title, sub) = contentColorsForBackground(effectiveArgb)
    return Triple(bg, title, sub)
}

/** 为半透明格子或图片背景上的文字提供高可读投影。 */
fun courseBlockTextShadow(foreground: Color, strong: Boolean): Shadow {
    val fgLum = relativeLuminance(colorToArgbLong(foreground))
    val shadowColor = if (fgLum >= 0.5) {
        Color.Black.copy(alpha = if (strong) 0.65f else 0.38f)
    } else {
        Color.White.copy(alpha = if (strong) 0.75f else 0.45f)
    }
    return Shadow(
        color = shadowColor,
        offset = Offset(0f, 1f),
        blurRadius = if (strong) 5f else 3f,
    )
}

private fun colorToArgbLong(color: Color): Long {
    val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
    return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
}

// ── 整表自动多彩配色方案 ──────────────────────────────────────────────────

private val VIBRANT_LIGHT = listOf(
    0xFFE84A69, 0xFF2CB589, 0xFF3E7BFA, 0xFFF08A24,
    0xFF7B61FF, 0xFF00ACC1, 0xFFE91E63, 0xFF43A047,
    0xFFFF7043, 0xFF5C6BC0, 0xFF26A69A, 0xFFAB47BC,
    0xFF039BE5, 0xFFD84315, 0xFF8E24AA, 0xFF558B2F,
)

private val VIBRANT_DARK = listOf(
    0xFF6B2336, 0xFF1A4F40, 0xFF203D73, 0xFF663B14,
    0xFF3C2E73, 0xFF144B57, 0xFF661A39, 0xFF214A27,
    0xFF663020, 0xFF2D3566, 0xFF174A45, 0xFF52255C,
    0xFF154763, 0xFF5E2514, 0xFF471A54, 0xFF2E471C,
)

private val PASTEL_LIGHT = listOf(
    0xFFFFD6E0, 0xFFCDEEE2, 0xFFD6E6FF, 0xFFFFE5CC,
    0xFFE7DBFF, 0xFFCFF2F7, 0xFFFFF0C2, 0xFFDCF2CE,
    0xFFFFDBD3, 0xFFDCE1FF, 0xFFD0F0EB, 0xFFF6D9F0,
    0xFFCFEAFF, 0xFFFFE0D6, 0xFFE5DCFA, 0xFFE8F2C9,
)

private val PASTEL_DARK = listOf(
    0xFF4D2936, 0xFF1F4238, 0xFF243854, 0xFF4F3824,
    0xFF372D52, 0xFF1E424A, 0xFF4D4221, 0xFF2B4226,
    0xFF522E27, 0xFF2A3152, 0xFF1E4540, 0xFF4A2B45,
    0xFF203E54, 0xFF4F322A, 0xFF352C4F, 0xFF394222,
)

private val MORANDI_LIGHT = listOf(
    0xFFE2C9C5, 0xFFC7D6CE, 0xFFC7D3E0, 0xFFE3D5C3,
    0xFFD4CCD9, 0xFFC6D8D8, 0xFFDFDEC6, 0xFFCED8C5,
    0xFFDDCAC0, 0xFFCBD1DD, 0xFFC9D9D2, 0xFFDCCCD4,
    0xFFC5D5DC, 0xFFDED1C8, 0xFFD1CEDB, 0xFFD7DAC7,
)

private val MORANDI_DARK = listOf(
    0xFF423130, 0xFF283831, 0xFF27323E, 0xFF42382B,
    0xFF362F3D, 0xFF263839, 0xFF3D3C2B, 0xFF2E3829,
    0xFF40322B, 0xFF2B303D, 0xFF283832, 0xFF3E3037,
    0xFF25353C, 0xFF3E342D, 0xFF312F3B, 0xFF35382B,
)

private val CANDY_LIGHT = listOf(
    0xFFFF5C8A, 0xFF00C49A, 0xFF2F80ED, 0xFFFF9F1C,
    0xFF9B51E0, 0xFF00B4D8, 0xFFFF6B6B, 0xFF52B788,
    0xFFFF7F50, 0xFF5E60CE, 0xFF06D6A0, 0xFFE056FD,
    0xFF38BDF8, 0xFFF97316, 0xFFEC4899, 0xFF84CC16,
)

private val CANDY_DARK = listOf(
    0xFF70213A, 0xFF125445, 0xFF1B3F70, 0xFF6B4310,
    0xFF472569, 0xFF104D5C, 0xFF6B2828, 0xFF214F3A,
    0xFF6B3420, 0xFF2D2E66, 0xFF125745, 0xFF5C216B,
    0xFF184E66, 0xFF663110, 0xFF631F44, 0xFF3B5712,
)

/** 按整表配色方案 + 界面风格 + 深浅色解析课程默认 `(背景色, 主文字色, 副文字色)`。 */
fun resolvePaletteCourseColors(
    courseCode: String,
    style: AppVisualStyle,
    preset: CoursePalettePreset,
    dark: Boolean,
): Triple<Color, Color, Color> {
    if (preset == CoursePalettePreset.STYLE_DEFAULT) {
        return styleCourseColors(courseCode, style, dark)
    }
    val list = when (preset) {
        CoursePalettePreset.VIBRANT -> if (dark) VIBRANT_DARK else VIBRANT_LIGHT
        CoursePalettePreset.PASTEL -> if (dark) PASTEL_DARK else PASTEL_LIGHT
        CoursePalettePreset.MORANDI -> if (dark) MORANDI_DARK else MORANDI_LIGHT
        CoursePalettePreset.CANDY -> if (dark) CANDY_DARK else CANDY_LIGHT
        CoursePalettePreset.STYLE_DEFAULT -> emptyList()
    }
    val idx = (courseCode.hashCode() and 0x7fffffff) % list.size
    val argb = list[idx]
    val (title, sub) = contentColorsForBackground(argb)
    return Triple(Color(argb), title, sub)
}

/** 供「课表设置」展示各整表配色方案的 6 枚色点预览。 */
fun palettePreviewSwatches(
    preset: CoursePalettePreset,
    style: AppVisualStyle,
    dark: Boolean,
): List<Color> {
    if (preset == CoursePalettePreset.STYLE_DEFAULT) {
        return listOf("A", "B", "C", "D", "E", "F").map { key ->
            styleCourseColors(key, style, dark).first.copy(alpha = 1f)
        }
    }
    val source = when (preset) {
        CoursePalettePreset.VIBRANT -> if (dark) VIBRANT_DARK else VIBRANT_LIGHT
        CoursePalettePreset.PASTEL -> if (dark) PASTEL_DARK else PASTEL_LIGHT
        CoursePalettePreset.MORANDI -> if (dark) MORANDI_DARK else MORANDI_LIGHT
        CoursePalettePreset.CANDY -> if (dark) CANDY_DARK else CANDY_LIGHT
        CoursePalettePreset.STYLE_DEFAULT -> emptyList()
    }
    return source.take(6).map { Color(it) }
}
