package com.zzupocket.app.ui.nav

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors

/**
 * 三风格自适应、支持「点击 + 手指横向滑选」跟手交互的底部导航栏：
 * - [AppVisualStyle.TACTILE]：哑光黑雕塑悬浮胶囊 + 橙色弹簧滑块；
 * - [AppVisualStyle.FLUID]：透光磨砂悬浮胶囊 + 柔光滑块；
 * - [AppVisualStyle.EDITORIAL]：超薄建筑极简底栏 + 0.5dp 顶线 + 锐利顶部滑动指示条。
 */
@Composable
fun AdaptiveBottomDock(
    destinations: List<Destination>,
    currentRoute: String?,
    hasUpdate: Boolean,
    transparentBar: Boolean,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current
    val activeIndex = remember(currentRoute, destinations) {
        destinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    }
    val currentActiveIndex by rememberUpdatedState(activeIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)

    fun handleScrubX(xPx: Float, widthPx: Float) {
        if (widthPx <= 0f || destinations.isEmpty()) return
        val idx = ((xPx / widthPx) * destinations.size).toInt().coerceIn(0, destinations.lastIndex)
        if (idx != currentActiveIndex) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            latestOnSelect(destinations[idx])
        }
    }

    when (style) {
        AppVisualStyle.EDITORIAL -> {
            // 瑞士极简：超薄贴底栏 + 0.5dp 建筑细线 + 顶部精准滑动指示条
            val barBg = if (transparentBar) {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
            }
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .background(barBg)
                    .navigationBarsPadding(),
            ) {
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
                )
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .pointerInput(destinations) {
                            detectHorizontalDragGestures { change, _ ->
                                handleScrubX(change.position.x, size.width.toFloat())
                            }
                        },
                ) {
                    val slotWidth = maxWidth / destinations.size
                    val indicatorOffset by animateDpAsState(
                        targetValue = slotWidth * activeIndex + (slotWidth - 28.dp) / 2,
                        animationSpec = spring(
                            dampingRatio = 0.75f,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "editorialIndicator",
                    )
                    // 顶部滑动细横线指示器
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(28.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEachIndexed { idx, dest ->
                            val selected = idx == activeIndex
                            val textColor by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                animationSpec = tween(160),
                                label = "edTabText",
                            )
                            val interaction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        onClick = {
                                            if (!selected) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelect(dest)
                                            }
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = textColor,
                                    )
                                    if (dest == Destination.CAMPUS && hasUpdate) {
                                        Box(
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 8.dp, y = (-2).dp)
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.error),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AppVisualStyle.TACTILE -> {
            // 硬件原子：哑光深黑雕塑悬浮胶囊 + 橙色物理弹簧滑块
            val dockBg = if (transparentBar) {
                TactileColors.MatteObsidian.copy(alpha = 0.76f)
            } else {
                if (dark) TactileColors.MatteObsidianHigh.copy(alpha = 0.96f) else TactileColors.MatteObsidian.copy(alpha = 0.96f)
            }
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = dockBg,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(
                    0.75.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.04f),
                        ),
                    ),
                ),
                modifier = modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .height(60.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(32.dp),
                        ambientColor = Color.Black.copy(alpha = 0.32f),
                        spotColor = Color.Black.copy(alpha = 0.36f),
                        clip = false,
                    ),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(5.dp)
                        .pointerInput(destinations) {
                            detectHorizontalDragGestures { change, _ ->
                                handleScrubX(change.position.x, size.width.toFloat())
                            }
                        },
                ) {
                    val slotWidth = maxWidth / destinations.size
                    val pillOffset by animateDpAsState(
                        targetValue = slotWidth * activeIndex,
                        animationSpec = spring(
                            dampingRatio = 0.68f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "tactilePillOffset",
                    )
                    // 连续物理滑动胶囊指示器
                    Box(
                        modifier = Modifier
                            .offset(x = pillOffset)
                            .width(slotWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(26.dp))
                            .background(TactileColors.AccentOrange),
                    )
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEachIndexed { idx, dest ->
                            val selected = idx == activeIndex
                            val fg by animateColorAsState(
                                targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.6f),
                                animationSpec = tween(150),
                                label = "tactileTabFg",
                            )
                            val scale by animateFloatAsState(
                                targetValue = if (selected) 1.03f else 1f,
                                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                                label = "tactileTabScale",
                            )
                            val interaction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        onClick = {
                                            if (!selected) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelect(dest)
                                            }
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    },
                                ) {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = fg,
                                    )
                                    if (dest == Destination.CAMPUS && hasUpdate && !selected) {
                                        Box(
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 7.dp, y = (-2).dp)
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(TactileColors.AccentOrange),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AppVisualStyle.FLUID -> {
            // 流体光感：悬浮透光玻璃胶囊 + 柔光滑动指示器
            val dockAlpha = when {
                transparentBar -> 0.45f
                dark -> 0.88f
                else -> 0.90f
            }
            val dockColor = if (dark) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = dockAlpha)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = dockAlpha)
            }
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = dockColor,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(
                    0.7.dp,
                    Brush.verticalGradient(
                        if (dark) {
                            listOf(
                                Color.White.copy(alpha = 0.18f),
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.85f),
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        },
                    ),
                ),
                modifier = modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .height(62.dp)
                    .shadow(
                        elevation = if (dark) 12.dp else 6.dp,
                        shape = RoundedCornerShape(30.dp),
                        ambientColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.12f),
                        spotColor = Color.Black.copy(alpha = if (dark) 0.5f else 0.14f),
                        clip = false,
                    ),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(5.dp)
                        .pointerInput(destinations) {
                            detectHorizontalDragGestures { change, _ ->
                                handleScrubX(change.position.x, size.width.toFloat())
                            }
                        },
                ) {
                    val slotWidth = maxWidth / destinations.size
                    val pillOffset by animateDpAsState(
                        targetValue = slotWidth * activeIndex,
                        animationSpec = spring(
                            dampingRatio = 0.7f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "fluidPillOffset",
                    )
                    Box(
                        modifier = Modifier
                            .offset(x = pillOffset)
                            .width(slotWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(25.dp))
                            .background(
                                if (dark) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                            ),
                    )
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEachIndexed { idx, dest ->
                            val selected = idx == activeIndex
                            val tint by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = tween(160),
                                label = "fluidTint",
                            )
                            val interaction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        onClick = {
                                            if (!selected) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelect(dest)
                                            }
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Box {
                                        Icon(
                                            imageVector = if (selected) dest.icon else dest.outlinedIcon,
                                            contentDescription = dest.label,
                                            tint = tint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        if (dest == Destination.CAMPUS && hasUpdate) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = 4.dp, y = (-2).dp)
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.error),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(1.dp))
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tint,
                                        maxLines = 1,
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
