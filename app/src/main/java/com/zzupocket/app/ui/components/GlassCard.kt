package com.zzupocket.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle

/**
 * 全应用风格自适应高质感卡片容器：
 * - [AppVisualStyle.TACTILE]：22dp 雕塑模块 + 顶部微斜面高光边 + 物理弹簧按压微缩；
 * - [AppVisualStyle.FLUID]：22dp 透光玻璃质感 + 柔和顶光渐变边 + 弹簧按压；
 * - [AppVisualStyle.EDITORIAL]：14dp 建筑极简平卡 + 0.6dp 锐利细线 + 轻量微缩；
 * 全程零列表硬阴影，保持 120Hz 丝滑帧率。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = defaultCardShape(),
    containerColor: Color = defaultCardColor(),
    border: BorderStroke = defaultCardBorder(),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val haptic = LocalHapticFeedback.current
        val scale by animateFloatAsState(
            targetValue = if (pressed && enabled) 0.972f else 1f,
            animationSpec = spring(
                dampingRatio = 0.58f,
                stiffness = Spring.StiffnessMedium,
            ),
            label = "cardPressScale",
        )
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
            modifier = modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        ) {
            Box(content = { content() })
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
            modifier = modifier,
        ) {
            Box(content = { content() })
        }
    }
}

@Composable
internal fun defaultCardShape(): Shape {
    return when (LocalVisualStyle.current) {
        AppVisualStyle.TACTILE -> RoundedCornerShape(22.dp)
        AppVisualStyle.FLUID -> RoundedCornerShape(22.dp)
        AppVisualStyle.EDITORIAL -> RoundedCornerShape(14.dp)
    }
}

@Composable
internal fun defaultCardColor(): Color {
    val dark = LocalIsDarkTheme.current
    val style = LocalVisualStyle.current
    val scheme = MaterialTheme.colorScheme
    return when (style) {
        AppVisualStyle.TACTILE -> if (dark) scheme.surfaceContainer else scheme.surfaceContainerLowest
        AppVisualStyle.FLUID -> if (dark) scheme.surfaceContainer.copy(alpha = 0.88f) else scheme.surfaceContainerLowest.copy(alpha = 0.88f)
        AppVisualStyle.EDITORIAL -> if (dark) scheme.surfaceContainer else scheme.surfaceContainerLowest
    }
}

@Composable
internal fun defaultCardBorder(highlighted: Boolean = false): BorderStroke {
    val dark = LocalIsDarkTheme.current
    val style = LocalVisualStyle.current
    val scheme = MaterialTheme.colorScheme
    if (highlighted) {
        return BorderStroke(
            width = 1.2.dp,
            color = scheme.primary.copy(alpha = if (dark) 0.72f else 0.58f),
        )
    }
    return when (style) {
        AppVisualStyle.TACTILE -> if (dark) {
            BorderStroke(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f),
                        scheme.outlineVariant.copy(alpha = 0.65f),
                        Color.Black.copy(alpha = 0.35f),
                    ),
                ),
            )
        } else {
            BorderStroke(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.95f),
                        scheme.outlineVariant.copy(alpha = 0.65f),
                    ),
                ),
            )
        }

        AppVisualStyle.FLUID -> BorderStroke(
            width = 0.7.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (dark) 0.18f else 0.75f),
                    scheme.outlineVariant.copy(alpha = if (dark) 0.45f else 0.42f),
                ),
            ),
        )

        AppVisualStyle.EDITORIAL -> BorderStroke(
            width = 0.6.dp,
            color = scheme.outlineVariant.copy(alpha = if (dark) 0.65f else 0.75f),
        )
    }
}
