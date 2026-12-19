package com.zzupocket.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.zzupocket.app.ui.theme.LocalIsDarkTheme

/**
 * 全应用统一的现代高质感卡片容器（融合版双态调优）：
 * - 浅色模式：纯净白/微调色 `surfaceContainerLowest` + 0.5dp 柔和细边，依靠画布色阶拉开层次；
 * - 深色模式：深邃石墨 `surfaceContainer` + 0.5dp 顶部微光渐变细边，利落克制；
 * - 去掉列表内昂贵的硬件阴影（`shadowElevation = 0.dp`），保障 120Hz 滚动丝滑跟手。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    containerColor: Color = defaultCardColor(),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val border = defaultCardBorder()
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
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
internal fun defaultCardColor(): Color {
    val dark = LocalIsDarkTheme.current
    return if (dark) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
}

@Composable
internal fun defaultCardBorder(highlighted: Boolean = false): BorderStroke {
    val dark = LocalIsDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    if (highlighted) {
        return BorderStroke(
            width = 1.dp,
            color = scheme.primary.copy(alpha = if (dark) 0.65f else 0.5f),
        )
    }
    return if (dark) {
        BorderStroke(
            width = 0.6.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.13f),
                    scheme.outlineVariant.copy(alpha = 0.55f),
                    scheme.outlineVariant.copy(alpha = 0.35f),
                ),
            ),
        )
    } else {
        BorderStroke(
            width = 0.6.dp,
            color = scheme.outlineVariant.copy(alpha = 0.55f),
        )
    }
}
