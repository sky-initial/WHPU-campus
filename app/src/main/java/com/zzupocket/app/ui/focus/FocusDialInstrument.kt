package com.zzupocket.app.ui.focus

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.domain.Phase
import com.zzupocket.app.domain.PomodoroClock
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.bouncyClickable
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 番茄钟圆环拖拽角度 → 专注分钟数换算（纯函数，含单测） */
object FocusDialMath {

    /**
     * 将相对于表盘圆心的 `(dx, dy)` 换算为 5..60 分钟（按 5 分钟步进吸合）。
     * 12 点钟方向为起点，顺时针旋转一周对应 60 分钟。
     */
    fun offsetToMinutes(
        dx: Float,
        dy: Float,
        minMinutes: Int = 5,
        maxMinutes: Int = 60,
        step: Int = 5,
    ): Int {
        // atan2(dy, dx): 3点=0, 6点=90, 9点=180, 12点=-90
        val degFromTop = ((atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI) + 90.0 + 360.0) % 360.0
        val rawMinutes = (degFromTop / 360.0) * maxMinutes
        val snapped = ((rawMinutes / step).roundToInt() * step)
        return if (snapped <= 0) maxMinutes else snapped.coerceIn(minMinutes, maxMinutes)
    }

    /** 将分钟数映射为 0f..1f 的表盘弧度占比（60 分钟满圈） */
    fun minutesToSweepRatio(minutes: Int, dialMaxMinutes: Int = 60): Float =
        (minutes.toFloat() / dialMaxMinutes.toFloat()).coerceIn(0.05f, 1f)
}

/**
 * 三风格自适应、支持「空闲时手指沿圆环拖拽调时长 + 每 5 分钟刻度轻震」的沉浸番茄钟表盘：
 * - [AppVisualStyle.TACTILE]：60 格精密旋转刻度盘 + 国际橙弧与机械指针 + 快捷时长分段胶囊；
 * - [AppVisualStyle.FLUID]：呼吸渐变光环表盘（计时中柔光脉动）；
 * - [AppVisualStyle.EDITORIAL]：瑞士极简超细圆环腕表。
 */
@Composable
internal fun FocusDialInstrument(
    ui: FocusUiState,
    onSetFocusMinutes: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val phase = ui.timer.phase
    val canDragAdjust = ui.timer.idle && phase == Phase.FOCUS
    val total = ui.displayTotalSeconds.coerceAtLeast(1)
    val remaining = if (ui.timer.idle) total else ui.timer.remainingSeconds
    val currentMinutes = (total / 60).coerceAtLeast(1)
    val sweepRatio = if (ui.timer.idle) {
        FocusDialMath.minutesToSweepRatio(currentMinutes)
    } else {
        (1f - ui.timer.progress).coerceIn(0f, 1f)
    }

    var lastSnapped by remember(currentMinutes) { mutableIntStateOf(currentMinutes) }
    val latestOnSet by rememberUpdatedState(onSetFocusMinutes)
    val latestCanDrag by rememberUpdatedState(canDragAdjust)

    // 流体光感运行时的呼吸脉动光晕
    val infinite = rememberInfiniteTransition(label = "fluidBreath")
    val breathAlpha by infinite.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "fluidGlowAlpha",
    )

    val dialDragModifier = Modifier.pointerInput(Unit) {
        detectDragGestures { change, _ ->
            if (!latestCanDrag) return@detectDragGestures
            val cx = size.width / 2f
            val cy = size.height / 2f
            val dx = change.position.x - cx
            val dy = change.position.y - cy
            // 仅在表盘环形区域附近响应拖拽，避免误触中心文字
            val distSq = dx * dx + dy * dy
            val minR = size.width * 0.18f
            if (distSq < minR * minR) return@detectDragGestures
            val snapped = FocusDialMath.offsetToMinutes(dx, dy)
            if (snapped != lastSnapped) {
                lastSnapped = snapped
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                latestOnSet(snapped)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 顶部专注标签胶囊
        StatusPill(
            text = buildString {
                append(
                    when {
                        ui.timer.idle -> "准备${phase.label}"
                        ui.timer.paused -> "${phase.label} · 已暂停"
                        else -> "${phase.label}中"
                    },
                )
                if (ui.tagName.isNotBlank()) append(" · ${ui.tagName}")
            },
            containerColor = when (style) {
                AppVisualStyle.TACTILE -> if (dark) TactileColors.MatteObsidianHigh else Color.White
                else -> scheme.primaryContainer.copy(alpha = if (dark) 0.5f else 0.72f)
            },
            contentColor = when (style) {
                AppVisualStyle.TACTILE -> scheme.onSurface
                else -> scheme.onPrimaryContainer
            },
        )

        Box(
            modifier = Modifier
                .size(264.dp)
                .then(dialDragModifier),
            contentAlignment = Alignment.Center,
        ) {
            when (style) {
                AppVisualStyle.TACTILE -> {
                    val accent = if (phase == Phase.FOCUS) TactileColors.AccentOrange else TactileColors.AccentEmerald
                    val bezelBg = if (dark) TactileColors.MatteObsidianHigh else Color.White
                    val innerBg = if (dark) TactileColors.MatteObsidian else Color(0xFFF6F6F9)
                    val tickMuted = scheme.onSurfaceVariant.copy(alpha = 0.25f)
                    val tickStrong = scheme.onSurface.copy(alpha = 0.55f)

                    Canvas(modifier = Modifier.size(264.dp)) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerR = size.minDimension / 2f - 4.dp.toPx()
                        // 外圈实体表壳底盘
                        drawCircle(color = bezelBg, radius = outerR, center = center)
                        drawCircle(
                            color = scheme.outlineVariant.copy(alpha = if (dark) 0.55f else 0.7f),
                            radius = outerR,
                            center = center,
                            style = Stroke(width = 1.dp.toPx()),
                        )

                        // 橙色/翡翠绿进度扫弧
                        val arcStroke = 20.dp.toPx()
                        val arcRadius = outerR - arcStroke / 2f - 4.dp.toPx()
                        drawArc(
                            color = accent.copy(alpha = 0.92f),
                            startAngle = -90f,
                            sweepAngle = 360f * sweepRatio,
                            useCenter = false,
                            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                            size = Size(arcRadius * 2f, arcRadius * 2f),
                            style = Stroke(width = arcStroke, cap = StrokeCap.Butt),
                        )

                        // 60 格精密刻度线
                        val tickOuter = outerR - 5.dp.toPx()
                        for (i in 0 until 60) {
                            val major = i % 5 == 0
                            val tickInner = tickOuter - if (major) 14.dp.toPx() else 8.dp.toPx()
                            val angleRad = (-90.0 + i * 6.0) * PI / 180.0
                            val frac = i / 60f
                            val inArc = frac <= sweepRatio
                            val lineColor = when {
                                inArc -> Color.White.copy(alpha = if (major) 0.9f else 0.55f)
                                major -> tickStrong
                                else -> tickMuted
                            }
                            drawLine(
                                color = lineColor,
                                start = Offset(
                                    center.x + (tickInner * cos(angleRad)).toFloat(),
                                    center.y + (tickInner * sin(angleRad)).toFloat(),
                                ),
                                end = Offset(
                                    center.x + (tickOuter * cos(angleRad)).toFloat(),
                                    center.y + (tickOuter * sin(angleRad)).toFloat(),
                                ),
                                strokeWidth = if (major) 1.8.dp.toPx() else 1.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }

                        // 内表盘
                        val innerR = outerR - arcStroke - 8.dp.toPx()
                        drawCircle(color = innerBg, radius = innerR, center = center)
                        drawCircle(
                            color = scheme.outlineVariant.copy(alpha = 0.4f),
                            radius = innerR,
                            center = center,
                            style = Stroke(width = 0.8.dp.toPx()),
                        )

                        // 机械指针尖端
                        val pointerAngle = (-90.0 + 360.0 * sweepRatio) * PI / 180.0
                        val pStart = innerR - 14.dp.toPx()
                        val pEnd = outerR - 4.dp.toPx()
                        drawLine(
                            color = accent,
                            start = Offset(
                                center.x + (pStart * cos(pointerAngle)).toFloat(),
                                center.y + (pStart * sin(pointerAngle)).toFloat(),
                            ),
                            end = Offset(
                                center.x + (pEnd * cos(pointerAngle)).toFloat(),
                                center.y + (pEnd * sin(pointerAngle)).toFloat(),
                            ),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                AppVisualStyle.FLUID -> {
                    val ringPrimary = if (phase == Phase.FOCUS) scheme.primary else scheme.tertiary
                    val ringSecondary = scheme.tertiary
                    val activeGlow = if (ui.timer.running) breathAlpha else 0.16f

                    Canvas(modifier = Modifier.size(264.dp)) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = size.minDimension / 2f - 18.dp.toPx()
                        // 外圈呼吸光晕
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    ringPrimary.copy(alpha = activeGlow),
                                    ringPrimary.copy(alpha = activeGlow * 0.25f),
                                    Color.Transparent,
                                ),
                                center = center,
                                radius = size.minDimension / 2f,
                            ),
                            radius = size.minDimension / 2f,
                            center = center,
                        )
                        // 底轨
                        drawCircle(
                            color = scheme.outlineVariant.copy(alpha = if (dark) 0.3f else 0.45f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 14.dp.toPx()),
                        )
                        // 发光渐变进度弧
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(ringPrimary, ringSecondary, ringPrimary),
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * sweepRatio,
                            useCenter = false,
                            topLeft = Offset(center.x - radius, center.y - radius),
                            size = Size(radius * 2f, radius * 2f),
                            style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }

                AppVisualStyle.EDITORIAL -> {
                    val accent = if (phase == Phase.FOCUS) scheme.primary else scheme.tertiary
                    Canvas(modifier = Modifier.size(252.dp)) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = size.minDimension / 2f - 12.dp.toPx()
                        drawCircle(
                            color = scheme.outlineVariant.copy(alpha = 0.65f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                        drawArc(
                            color = accent,
                            startAngle = -90f,
                            sweepAngle = 360f * sweepRatio,
                            useCenter = false,
                            topLeft = Offset(center.x - radius, center.y - radius),
                            size = Size(radius * 2f, radius * 2f),
                            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }

            // 居中大号等宽倒计时
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = PomodoroClock.format(remaining),
                    fontSize = 46.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.displaySmall.tabular(),
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                val caption = when {
                    canDragAdjust -> "拖动圆环可调时长"
                    ui.timer.snapshot.focusRound > 0 && ui.prefs.longBreakEvery > 0 ->
                        "第 ${ui.timer.snapshot.focusRound % ui.prefs.longBreakEvery}/${ui.prefs.longBreakEvery} 轮"
                    else -> phase.label
                }
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        // 空闲专注态快捷时长胶囊（25m / 45m / 60m）
        if (canDragAdjust) {
            val presets = listOf(25, 45, 60)
            Surface(
                shape = CircleShape,
                color = if (dark) scheme.surfaceContainer else scheme.surfaceContainerLowest,
                border = BorderStroke(0.6.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEach { mins ->
                        val active = currentMinutes == mins
                        val activeBg = if (style == AppVisualStyle.TACTILE) TactileColors.AccentOrange else scheme.primary
                        val activeFg = if (style == AppVisualStyle.TACTILE) Color.White else scheme.onPrimary
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) activeBg else Color.Transparent)
                                .bouncyClickable(pressedScale = 0.94f) { onSetFocusMinutes(mins) }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${mins}m",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) activeFg else scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
