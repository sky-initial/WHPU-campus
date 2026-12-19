package com.zzupocket.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzupocket.app.data.prefs.DarkMode
import com.zzupocket.app.data.prefs.ThemePreset

/** 当前是否处于深色主题，供自定义卡片微光描边与高对比配色读取 */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * 统一排版规范：拉大标题与正文的字重对比，收紧大字距，保证中文与数字读感克制清晰。
 */
val AppTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.15).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.2.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.3.sp,
    ),
)

/** 更柔和的现代圆角层级 */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** 数值专用等宽样式扩展，防止金额/倒计时/绩点抖动错位 */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/**
 * 全应用主题（融合版双态调优）：
 * - 浅色模式：采用 M3 Expressive 柔和色阶，极浅带色画布 + 纯净通透卡片，无需厚重阴影即可拉开层次；
 * - 深色模式：采用深邃石墨画布（融入微量主题色调）+ 高对比卡片底 + 0.5dp 微光细边，告别发灰发糊。
 */
@Composable
fun ZZUPocketTheme(
    darkMode: DarkMode = DarkMode.SYSTEM,
    preset: ThemePreset = ThemePreset.DYNAMIC,
    content: @Composable () -> Unit,
) {
    val dark = when (darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val rawScheme = rememberAppColorScheme(preset = preset, dark = dark)
    val colorScheme = remember(rawScheme, dark) { refineColorScheme(rawScheme, dark) }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = {
            CompositionLocalProvider(
                LocalIsDarkTheme provides dark,
                androidx.compose.material3.LocalContentColor provides colorScheme.onSurface,
                content = content,
            )
        },
    )
}

/**
 * 对动态取色与预设配色做轻度表面层级精修，保留主/辅/强调色不变，只优化画布与卡片层次对比。
 */
internal fun refineColorScheme(base: ColorScheme, dark: Boolean): ColorScheme {
    return if (dark) {
        val obsidianBase = Color(0xFF0B0D12)
        val cardBase = Color(0xFF14171F)
        val highCardBase = Color(0xFF1B1F2A)
        val tintedBg = lerp(obsidianBase, base.primary, 0.03f)
        val tintedCard = lerp(cardBase, base.primary, 0.045f)
        val tintedHigh = lerp(highCardBase, base.primary, 0.06f)
        base.copy(
            background = tintedBg,
            surface = tintedBg,
            surfaceContainerLowest = Color(0xFF080A0E),
            surfaceContainerLow = lerp(Color(0xFF10131A), base.primary, 0.035f),
            surfaceContainer = tintedCard,
            surfaceContainerHigh = tintedHigh,
            surfaceContainerHighest = lerp(Color(0xFF232836), base.primary, 0.07f),
            outlineVariant = lerp(Color(0xFF2A303E), base.primary, 0.12f),
        )
    } else {
        val canvas = lerp(base.surfaceContainerLow, Color(0xFFF6F8F7), 0.35f)
        val pureCard = lerp(Color.White, base.surfaceContainerLowest, 0.4f)
        base.copy(
            background = canvas,
            surface = canvas,
            surfaceContainerLowest = pureCard,
            surfaceContainerLow = lerp(base.surfaceContainerLow, base.primary, 0.02f),
            surfaceContainer = lerp(base.surfaceContainer, base.primary, 0.025f),
            outlineVariant = lerp(base.outlineVariant, base.surface, 0.2f),
        )
    }
}

/**
 * 按预设算出配色。
 *
 * 单独抽出来是给「外观」页做实时预览用的 —— 预览某套配色时，当前主题还不是它。
 */
@Composable
fun rememberAppColorScheme(
    preset: ThemePreset,
    dark: Boolean,
    variant: SchemeVariant = SchemeVariant.TONAL_SPOT,
): ColorScheme {
    val context = LocalContext.current
    return remember(preset, dark, variant) {
        val seed = preset.seedArgb
        if (seed == null) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            MaterialYouScheme.fromSeed(seedArgb = seed, dark = dark, variant = variant)
        }
    }
}
