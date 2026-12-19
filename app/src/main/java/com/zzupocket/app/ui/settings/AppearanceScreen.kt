package com.zzupocket.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.DarkMode
import com.zzupocket.app.data.prefs.ThemePreset
import com.zzupocket.app.data.prefs.UiPrefs
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.bouncyClickable
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.MaterialYouScheme
import com.zzupocket.app.ui.theme.TactileColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private fun ThemePreset.label(): String = when (this) {
    ThemePreset.DYNAMIC -> "跟随壁纸（动态取色）"
    ThemePreset.PURPLE -> "紫"
    ThemePreset.BLUE -> "蓝"
    ThemePreset.TEAL -> "青"
    ThemePreset.GREEN -> "绿"
    ThemePreset.AMBER -> "琥珀"
    ThemePreset.PINK -> "玫红"
    ThemePreset.GRAPHITE -> "石墨"
}

private fun DarkMode.label(): String = when (this) {
    DarkMode.SYSTEM -> "跟随系统"
    DarkMode.LIGHT -> "浅色"
    DarkMode.DARK -> "深色"
}

private fun AppVisualStyle.title(): String = when (this) {
    AppVisualStyle.TACTILE -> "硬件原子"
    AppVisualStyle.FLUID -> "流体光感"
    AppVisualStyle.EDITORIAL -> "瑞士极简"
}

private fun AppVisualStyle.tagline(): String = when (this) {
    AppVisualStyle.TACTILE -> "雕塑模块 · 机械仪表"
    AppVisualStyle.FLUID -> "呼吸光晕 · 透光玻璃"
    AppVisualStyle.EDITORIAL -> "建筑细线 · 极致留白"
}

class AppearanceViewModel : ViewModel() {

    private val store = AppGraph.uiPrefsStore

    private val _state = MutableStateFlow(UiPrefs())
    val state: StateFlow<UiPrefs> = _state.asStateFlow()

    init {
        viewModelScope.launch { store.flow.collect { _state.value = it } }
    }

    fun setVisualStyle(style: AppVisualStyle) {
        viewModelScope.launch { store.setVisualStyle(style) }
    }

    fun setPreset(preset: ThemePreset) {
        viewModelScope.launch { store.setThemePreset(preset) }
    }

    fun setDarkMode(mode: DarkMode) {
        viewModelScope.launch { store.setDarkMode(mode) }
    }
}

/**
 * 「外观与视觉风格」页：
 * 支持实时切换三套界面视觉体系（硬件原子 / 流体光感 / 瑞士极简）、深浅色模式及动态/预设主题色。
 */
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    vm: AppearanceViewModel = viewModel(),
) {
    val prefs by vm.state.collectAsStateWithLifecycle()
    val dark = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(title = "外观与视觉风格", onBack = onBack, centered = true) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ① 三套视觉风格实时切换卡片
            item(key = "visual_style") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("界面风格 · 点击即时切换")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AppVisualStyle.entries.forEach { candidate ->
                            VisualStyleOptionCard(
                                style = candidate,
                                selected = prefs.visualStyle == candidate,
                                onClick = { vm.setVisualStyle(candidate) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // ② 深浅色模式
            item(key = "dark_mode") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("深浅色")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        DarkMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = prefs.darkMode == mode,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    vm.setDarkMode(mode)
                                },
                                shape = SegmentedButtonDefaults.itemShape(idx, DarkMode.entries.size),
                            ) {
                                Text(mode.label())
                            }
                        }
                    }
                }
            }

            // ③ 主题配色
            item(key = "theme_presets") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("主题色")
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            ThemePreset.entries.forEachIndexed { idx, preset ->
                                PresetRow(
                                    preset = preset,
                                    selected = prefs.themePreset == preset,
                                    dark = dark,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        vm.setPreset(preset)
                                    },
                                    showDivider = idx < ThemePreset.entries.lastIndex,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "appearance_note") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("说明", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "• 三套视觉风格（硬件原子 / 流体光感 / 瑞士极简）均独立适配浅色与深色模式，点击后全应用即时生效。\n" +
                                "• 「跟随壁纸」使用系统 Material You 动态取色，其余预设由种子色通过 M3 算法生成和谐色板。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VisualStyleOptionCard(
    style: AppVisualStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val highlightColor = if (style == AppVisualStyle.TACTILE) TactileColors.AccentOrange else scheme.primary
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) scheme.surfaceContainerHigh else scheme.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.6.dp else 0.6.dp,
            color = if (selected) highlightColor else scheme.outlineVariant.copy(alpha = 0.65f),
        ),
        modifier = modifier.bouncyClickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 迷你实时缩略预览图
            StyleMiniThumbnail(style = style)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = style.title(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已选",
                            tint = highlightColor,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Text(
                    text = style.tagline(),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StyleMiniThumbnail(style: AppVisualStyle) {
    when (style) {
        AppVisualStyle.TACTILE -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFEFEFF2))
                    .padding(7.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xFF16181D))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(TactileColors.AccentOrange))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(18.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White),
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(18.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF21242C)),
                        )
                    }
                }
            }
        }

        AppVisualStyle.FLUID -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFF1E5673), Color(0xFF0A0F1A)),
                        ),
                    )
                    .padding(7.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.6.dp, Color(0xFF5EEAD4).copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(18.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color.White.copy(alpha = 0.10f)),
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(18.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF38BDF8).copy(alpha = 0.25f)),
                        )
                    }
                }
            }
        }

        AppVisualStyle.EDITORIAL -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFAFAFA))
                    .border(0.6.dp, Color(0xFFE0E2E8), RoundedCornerShape(12.dp))
                    .padding(8.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.width(2.5.dp).height(18.dp).background(Color(0xFF2B4C7E)))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.width(34.dp).height(5.dp).background(Color(0xFF181A20)))
                            Box(Modifier.width(22.dp).height(3.dp).background(Color(0xFFB5BAC6)))
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(0.7.dp).background(Color(0xFFDADCE2)))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(18.dp).height(4.dp).background(Color(0xFF181A20)))
                        Box(Modifier.width(18.dp).height(4.dp).background(Color(0xFF181A20)))
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetRow(
    preset: ThemePreset,
    selected: Boolean,
    dark: Boolean,
    onClick: () -> Unit,
    showDivider: Boolean,
) {
    val swatches = rememberPresetSwatches(preset, dark)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(width = 56.dp, height = 28.dp)) {
                swatches.forEachIndexed { index, color ->
                    Swatch(color = color, offsetIndex = index)
                }
            }
            Text(
                text = preset.label(),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "已选中",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 84.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun Swatch(color: Color, offsetIndex: Int) {
    Box(
        Modifier
            .padding(start = (offsetIndex * 14).dp)
            .size(28.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    )
}

@Composable
private fun rememberPresetSwatches(preset: ThemePreset, dark: Boolean): List<Color> {
    val context = LocalContext.current
    return remember(preset, dark) {
        val scheme = preset.seedArgb?.let { seed ->
            MaterialYouScheme.fromSeed(seedArgb = seed, dark = dark)
        } ?: if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        listOf(scheme.primary, scheme.primaryContainer, scheme.tertiary)
    }
}
