package com.zzupocket.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle

/**
 * 物理弹簧按压反馈：按下瞬间微缩至 [pressedScale]，松手弹簧回弹，同时可选触发轻触震动。
 * 全程仅操作 `graphicsLayer`，不触发布局重测，120Hz 列表滚动与点击零卡顿。
 */
fun Modifier.bouncyClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.968f,
    haptic: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.56f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "bouncyScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        )
}

/**
 * 仅在 [AppVisualStyle.FLUID] 模式下渲染顶部极柔和的环境光晕（纯 GPU 径向渐变，零布局开销）。
 */
@Composable
fun AmbientAtmosphereLayer(
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val style = LocalVisualStyle.current
    if (style != AppVisualStyle.FLUID) return
    val dark = LocalIsDarkTheme.current
    val tertiary = MaterialTheme.colorScheme.tertiary
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val topAlpha = if (dark) 0.24f else 0.16f
                val sideAlpha = if (dark) 0.14f else 0.10f
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = topAlpha),
                            accentColor.copy(alpha = topAlpha * 0.35f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.22f, size.height * 0.04f),
                        radius = size.width * 0.92f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tertiary.copy(alpha = sideAlpha),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.10f),
                        radius = size.width * 0.65f,
                    ),
                )
            },
    )
}
