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
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.DarkMode
import com.zzupocket.app.data.prefs.ThemePreset

/** 当前是否处于深色主题 */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/** 当前启用的全应用视觉风格（硬件原子 / 流体光感 / 瑞士极简） */
val LocalVisualStyle = staticCompositionLocalOf { AppVisualStyle.TACTILE }

/** 硬件原子专属功能强调色 */
object TactileColors {
    val AccentOrange = Color(0xFFFF5A1F)
    val AccentEmerald = Color(0xFF16A34A)
    val MatteObsidian = Color(0xFF16181D)
    val MatteObsidianHigh = Color(0xFF21242C)
}

/**
 * 统一排版规范：强字重反差 + 紧字距大标题 + 等宽数字支撑高级读感。
 */
val AppTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.35).sp,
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
        letterSpacing = 0.35.sp,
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
 * 全应用主题（三风格视觉引擎）：
 * - [AppVisualStyle.TACTILE]：硬件原子质感（默认）
 * - [AppVisualStyle.FLUID]：流体光感
 * - [AppVisualStyle.EDITORIAL]：瑞士极简编辑风
 */
@Composable
fun ZZUPocketTheme(
    darkMode: DarkMode = DarkMode.SYSTEM,
    preset: ThemePreset = ThemePreset.DYNAMIC,
    visualStyle: AppVisualStyle = AppVisualStyle.TACTILE,
    content: @Composable () -> Unit,
) {
    val dark = when (darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val rawScheme = rememberAppColorScheme(preset = preset, dark = dark)
    val colorScheme = remember(rawScheme, dark, visualStyle) {
        refineColorScheme(rawScheme, dark = dark, style = visualStyle)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = {
            CompositionLocalProvider(
                LocalIsDarkTheme provides dark,
                LocalVisualStyle provides visualStyle,
                androidx.compose.material3.LocalContentColor provides colorScheme.onSurface,
                content = content,
            )
        },
    )
}

/**
 * 按视觉风格与深浅色精修表面层级，保留主/辅/动态取色核心色，确保每套风格都有鲜明高级质感。
 */
internal fun refineColorScheme(
    base: ColorScheme,
    dark: Boolean,
    style: AppVisualStyle = AppVisualStyle.TACTILE,
): ColorScheme = when (style) {
    AppVisualStyle.TACTILE -> {
        if (dark) {
            val canvas = Color(0xFF0A0B0E)
            val card = Color(0xFF15171D)
            val high = Color(0xFF1E212A)
            base.copy(
                background = canvas,
                surface = canvas,
                surfaceContainerLowest = Color(0xFF07080A),
                surfaceContainerLow = Color(0xFF101217),
                surfaceContainer = card,
                surfaceContainerHigh = high,
                surfaceContainerHighest = Color(0xFF282C38),
                outlineVariant = Color(0xFF2A2E3A),
            )
        } else {
            val stoneCanvas = Color(0xFFEFEFF2)
            base.copy(
                background = stoneCanvas,
                surface = stoneCanvas,
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF6F6F8),
                surfaceContainer = Color(0xFFFFFFFF),
                surfaceContainerHigh = Color(0xFFE5E6EB),
                outlineVariant = Color(0xFFD5D7DE),
            )
        }
    }

    AppVisualStyle.FLUID -> {
        if (dark) {
            val obsidian = lerp(Color(0xFF080B12), base.primary, 0.045f)
            val glass = lerp(Color(0xFF121824), base.primary, 0.065f)
            val glassHigh = lerp(Color(0xFF1A2233), base.primary, 0.09f)
            base.copy(
                background = obsidian,
                surface = obsidian,
                surfaceContainerLowest = Color(0xFF05080D),
                surfaceContainerLow = lerp(Color(0xFF0D121C), base.primary, 0.05f),
                surfaceContainer = glass,
                surfaceContainerHigh = glassHigh,
                surfaceContainerHighest = lerp(Color(0xFF222D42), base.primary, 0.11f),
                outlineVariant = lerp(Color(0xFF28344A), base.primary, 0.16f),
            )
        } else {
            val mist = lerp(base.surfaceContainerLow, Color(0xFFF3F7F9), 0.45f)
            val luminous = lerp(Color.White, base.surfaceContainerLowest, 0.35f)
            base.copy(
                background = mist,
                surface = mist,
                surfaceContainerLowest = luminous,
                surfaceContainerLow = lerp(mist, base.primary, 0.03f),
                surfaceContainer = lerp(luminous, base.primary, 0.025f),
                outlineVariant = lerp(base.outlineVariant, base.primary, 0.12f),
            )
        }
    }

    AppVisualStyle.EDITORIAL -> {
        if (dark) {
            val inkCanvas = Color(0xFF07080A)
            base.copy(
                background = inkCanvas,
                surface = inkCanvas,
                surfaceContainerLowest = Color(0xFF050608),
                surfaceContainerLow = Color(0xFF0E1014),
                surfaceContainer = Color(0xFF111318),
                surfaceContainerHigh = Color(0xFF191C24),
                outlineVariant = Color(0xFF262A34),
            )
        } else {
            val paper = Color(0xFFFAFAFA)
            base.copy(
                background = paper,
                surface = paper,
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF4F4F6),
                surfaceContainer = Color(0xFFFFFFFF),
                surfaceContainerHigh = Color(0xFFECEEF2),
                outlineVariant = Color(0xFFE0E2E8),
            )
        }
    }
}

/**
 * 按预设算出配色。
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
