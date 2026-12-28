package com.zzupocket.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.whpu.WhpuGradeGpaCalculator
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 机械指针/发光能量环电费表盘（按视觉风格自适应）。
 * [ratio] 取值 0f..1f，如按 ¥0..¥150 映射表盘刻度位置。
 */
@Composable
fun ElectricityMeterDial(
    balanceYuan: Double?,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    val isLow = balanceYuan != null && balanceYuan < 15.0
    val targetRatio = remember(balanceYuan) {
        if (balanceYuan == null) 0f else (balanceYuan / 120.0).toFloat().coerceIn(0.04f, 1f)
    }
    val animatedRatio by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "meterNeedle",
    )

    when (style) {
        AppVisualStyle.TACTILE -> {
            val tickMuted = scheme.onSurfaceVariant.copy(alpha = 0.28f)
            val tickActive = if (isLow) TactileColors.AccentOrange else scheme.onSurface
            val needleColor = if (isLow) TactileColors.AccentOrange else scheme.onSurface
            Canvas(modifier = modifier.size(width = 96.dp, height = 56.dp)) {
                val cx = size.width / 2f
                val cy = size.height * 0.88f
                val outerR = size.minDimension * 0.86f
                val innerR = outerR - 9.dp.toPx()
                val ticks = 19
                for (i in 0 until ticks) {
                    val frac = i.toFloat() / (ticks - 1)
                    val angleRad = PI + frac * PI
                    val active = balanceYuan != null && frac <= animatedRatio
                    val start = Offset(
                        x = cx + (innerR * cos(angleRad)).toFloat(),
                        y = cy + (innerR * sin(angleRad)).toFloat(),
                    )
                    val end = Offset(
                        x = cx + (outerR * cos(angleRad)).toFloat(),
                        y = cy + (outerR * sin(angleRad)).toFloat(),
                    )
                    drawLine(
                        color = if (active) tickActive else tickMuted,
                        start = start,
                        end = end,
                        strokeWidth = if (i % 6 == 0) 2.2.dp.toPx() else 1.4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                // 指针
                val needleAngle = PI + animatedRatio * PI
                val needleLen = innerR - 4.dp.toPx()
                drawLine(
                    color = needleColor,
                    start = Offset(cx, cy),
                    end = Offset(
                        x = cx + (needleLen * cos(needleAngle)).toFloat(),
                        y = cy + (needleLen * sin(needleAngle)).toFloat(),
                    ),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(color = needleColor, radius = 3.5.dp.toPx(), center = Offset(cx, cy))
            }
        }

        AppVisualStyle.FLUID -> {
            val trackColor = scheme.outlineVariant.copy(alpha = if (dark) 0.35f else 0.45f)
            val arcColor = if (isLow) scheme.error else scheme.primary
            Box(modifier = modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(64.dp)) {
                    val stroke = 6.dp.toPx()
                    val pad = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(
                        color = trackColor,
                        startAngle = 140f,
                        sweepAngle = 260f,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    if (balanceYuan != null) {
                        drawArc(
                            brush = Brush.sweepGradient(listOf(arcColor.copy(alpha = 0.6f), arcColor)),
                            startAngle = 140f,
                            sweepAngle = 260f * animatedRatio,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = arcColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        AppVisualStyle.EDITORIAL -> {
            val accent = if (isLow) scheme.error else scheme.primary
            val track = scheme.outlineVariant.copy(alpha = 0.45f)
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(track),
            ) {
                if (balanceYuan != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedRatio)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
            }
        }
    }
}

/**
 * 机械翻页式考试倒计时数字（如 `0` `5` 天）。
 */
@Composable
fun FlipCountdownDigits(
    daysLeft: Int?,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    val digits = remember(daysLeft) {
        when {
            daysLeft == null -> listOf("-", "-")
            daysLeft < 0 -> listOf("0", "0")
            daysLeft < 10 -> listOf("0", daysLeft.toString())
            daysLeft < 100 -> listOf((daysLeft / 10).toString(), (daysLeft % 10).toString())
            else -> listOf("9", "9")
        }
    }

    if (style == AppVisualStyle.TACTILE) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            digits.forEach { ch ->
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 46.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (dark) TactileColors.MatteObsidianHigh else TactileColors.MatteObsidian),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = ch,
                        style = MaterialTheme.typography.headlineMedium.tabular(),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    // 翻页中缝线
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.Black.copy(alpha = 0.55f)),
                    )
                }
            }
            Text(
                text = if (daysLeft != null) "天" else "",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, bottom = 4.dp),
            )
        }
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = daysLeft?.coerceAtLeast(0)?.toString() ?: "—",
                style = MaterialTheme.typography.displaySmall.tabular(),
                fontWeight = FontWeight.Bold,
                color = if (daysLeft != null && daysLeft <= 3) scheme.error else scheme.onSurface,
            )
            if (daysLeft != null) {
                Text(
                    text = "天后",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
        }
    }
}

/**
 * 精密刻度 GPA 进度标尺（硬件原子用精密标尺 + 滑块；流体用微光柱；瑞士极简用极细线）。
 */
@Composable
fun GpaPrecisionScale(
    gpa: Double?,
    maxGpa: Double = WhpuGradeGpaCalculator.DEFAULT_MAX_GPA,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    val scheme = MaterialTheme.colorScheme
    val safeMax = remember(maxGpa) {
        maxGpa.takeIf { it.isFinite() }
            ?.coerceIn(WhpuGradeGpaCalculator.MIN_MAX_GPA, WhpuGradeGpaCalculator.MAX_MAX_GPA)
            ?: WhpuGradeGpaCalculator.DEFAULT_MAX_GPA
    }
    val ratio = remember(gpa, safeMax) { ((gpa ?: 0.0) / safeMax).toFloat().coerceIn(0f, 1f) }
    val animatedRatio by animateFloatAsState(
        targetValue = ratio,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "gpaScale",
    )

    when (style) {
        AppVisualStyle.TACTILE -> {
            val track = scheme.outlineVariant.copy(alpha = 0.5f)
            val fill = TactileColors.AccentOrange
            Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
                    val midY = size.height / 2f
                    drawRoundRect(
                        color = track,
                        topLeft = Offset(0f, midY - 2.dp.toPx()),
                        size = Size(size.width, 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    )
                    if (gpa != null) {
                        val activeW = (size.width * animatedRatio).coerceAtLeast(4.dp.toPx())
                        drawRoundRect(
                            color = scheme.onSurface,
                            topLeft = Offset(0f, midY - 2.dp.toPx()),
                            size = Size(activeW, 4.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                        // 游标刻度块
                        drawRoundRect(
                            color = fill,
                            topLeft = Offset((activeW - 2.dp.toPx()).coerceIn(0f, size.width - 4.dp.toPx()), 0f),
                            size = Size(4.dp.toPx(), size.height),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("0.0", style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
                    Text(
                        WhpuGradeGpaCalculator.formatMaxGpa(safeMax),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        AppVisualStyle.FLUID -> {
            val heights = remember(animatedRatio) {
                listOf(0.35f, 0.52f, 0.45f, 0.72f, (animatedRatio * 0.95f).coerceAtLeast(0.25f), (animatedRatio).coerceAtLeast(0.3f))
            }
            Row(
                modifier = modifier.fillMaxWidth().height(36.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                heights.forEachIndexed { idx, h ->
                    val highlight = idx >= heights.lastIndex - 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((36f * h).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                if (highlight) scheme.primary else scheme.primary.copy(alpha = 0.28f),
                            ),
                    )
                }
            }
        }

        AppVisualStyle.EDITORIAL -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(scheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                if (gpa != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedRatio)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(scheme.primary),
                    )
                }
            }
        }
    }
}

/**
 * 精密实体感校园卡微缩主卡（带矢量 EMV 金属芯片图案与大号等宽余额）。
 */
@Composable
fun MiniPhysicalCampusCard(
    balanceText: String,
    subtitle: String,
    cardTail: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalVisualStyle.current
    val dark = LocalIsDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val bgBrush = remember(style, dark, primary) {
        when (style) {
            AppVisualStyle.TACTILE -> Brush.linearGradient(
                listOf(Color(0xFF181A20), Color(0xFF252730), Color(0xFF141519)),
            )
            AppVisualStyle.FLUID -> Brush.linearGradient(
                listOf(
                    lerp(Color(0xFF121C2A), primary, 0.25f),
                    lerp(Color(0xFF1B2B42), primary, 0.45f),
                ),
            )
            AppVisualStyle.EDITORIAL -> Brush.linearGradient(
                listOf(
                    if (dark) Color(0xFF161820) else Color(0xFF181B22),
                    if (dark) Color(0xFF1F222C) else Color(0xFF232733),
                ),
            )
        }
    }
    val shape = if (style == AppVisualStyle.EDITORIAL) RoundedCornerShape(14.dp) else RoundedCornerShape(22.dp)

    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(
            0.8.dp,
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))),
        ),
        modifier = modifier
            .fillMaxWidth()
            .bouncyClickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush)
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "校园卡",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        if (!cardTail.isNullOrBlank()) {
                            Text(
                                text = "•••• $cardTail",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                    }
                    // 矢量 EMV 芯片微缩图案
                    EmvChipGraphic(
                        accent = if (style == AppVisualStyle.TACTILE) Color(0xFFE0B872) else Color(0xFFC8D3E0),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = balanceText,
                        style = MaterialTheme.typography.displaySmall.tabular(),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmvChipGraphic(accent: Color) {
    Canvas(modifier = Modifier.size(width = 30.dp, height = 22.dp)) {
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
        val line = Color.Black.copy(alpha = 0.35f)
        val stroke = 0.9.dp.toPx()
        drawLine(line, Offset(size.width * 0.34f, 0f), Offset(size.width * 0.34f, size.height), stroke)
        drawLine(line, Offset(size.width * 0.66f, 0f), Offset(size.width * 0.66f, size.height), stroke)
        drawLine(line, Offset(0f, size.height * 0.5f), Offset(size.width * 0.34f, size.height * 0.5f), stroke)
        drawLine(line, Offset(size.width * 0.66f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), stroke)
    }
}

/**
 * 机械分段进度条（硬件原子用于正在上课 / 倒计时，流体与极简使用平滑线）。
 */
@Composable
fun SegmentedLiveProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    darkSurface: Boolean = true,
) {
    val style = LocalVisualStyle.current
    val primary = MaterialTheme.colorScheme.primary
    val clamped = progress.coerceIn(0f, 1f)
    when (style) {
        AppVisualStyle.TACTILE -> {
            val segments = 20
            val activeCount = (clamped * segments).toInt().coerceIn(0, segments)
            Row(
                modifier = modifier.fillMaxWidth().height(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            ) {
                for (i in 0 until segments) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(
                                if (i < activeCount) TactileColors.AccentOrange
                                else (if (darkSurface) Color.White else MaterialTheme.colorScheme.onSurface).copy(alpha = 0.14f),
                            ),
                    )
                }
            }
        }

        else -> {
            val trackColor = (if (darkSurface) Color.White else MaterialTheme.colorScheme.outlineVariant).copy(alpha = 0.25f)
            val fillColor = if (darkSurface && style == AppVisualStyle.FLUID) primary else primary
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(trackColor),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clamped.coerceAtLeast(0.03f))
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(fillColor),
                )
            }
        }
    }
}
