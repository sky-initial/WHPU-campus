package com.zzupocket.app.ui.schedule

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.zzupocket.app.core.WeekMath
import com.zzupocket.app.data.repo.ScheduleRepository
import com.zzupocket.app.data.whpu.ScheduleExportBundle
import com.zzupocket.app.data.whpu.ScheduleExportOptions
import com.zzupocket.app.data.whpu.ScheduleExporter
import com.zzupocket.app.data.whpu.WhpuCalendar
import java.io.OutputStream
import java.time.format.DateTimeFormatter

/**
 * 纯原生 Canvas 离屏渲染某教学周课表为高清 PNG，不依赖 Compose 视图树。
 */
object ScheduleImageRenderer {
    private val blockPalette = listOf(
        Color.rgb(0xD8, 0xE6, 0xFF) to Color.rgb(0x16, 0x35, 0x61),
        Color.rgb(0xD5, 0xF3, 0xE3) to Color.rgb(0x12, 0x45, 0x30),
        Color.rgb(0xFF, 0xE6, 0xD3) to Color.rgb(0x5E, 0x2F, 0x10),
        Color.rgb(0xEB, 0xDC, 0xFF) to Color.rgb(0x3D, 0x1F, 0x68),
        Color.rgb(0xFF, 0xDA, 0xE6) to Color.rgb(0x63, 0x1A, 0x37),
        Color.rgb(0xD3, 0xF0, 0xF7) to Color.rgb(0x12, 0x43, 0x52),
    )
    private val customColor = Color.rgb(0xF6, 0xEA, 0xC8) to Color.rgb(0x52, 0x3E, 0x0B)

    fun writeWeekPng(
        out: OutputStream,
        bundle: ScheduleExportBundle,
        options: ScheduleExportOptions,
        weekIndex: Int,
        showWeekend: Boolean,
    ): Boolean {
        val bitmap = renderWeekBitmap(bundle, options, weekIndex, showWeekend)
        return try {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } finally {
            bitmap.recycle()
        }
    }

    fun renderWeekBitmap(
        bundle: ScheduleExportBundle,
        options: ScheduleExportOptions,
        weekIndex: Int,
        showWeekend: Boolean,
    ): Bitmap {
        val periods = bundle.periods.sortedBy { it.indexNo }
        val maxUnit = (periods.maxOfOrNull { it.indexNo } ?: 11).coerceAtLeast(10)
        val dayCount = if (showWeekend) 7 else 5

        val width = 1080
        val padX = 28f
        val headerH = 128f
        val dayHeaderH = 68f
        val unitColW = 104f
        val cellH = 124f
        val footerH = 64f
        val height = (headerH + dayHeaderH + maxUnit * cellH + footerH).toInt()

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(0xFA, 0xFB, 0xFD))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x18, 0x1C, 0x24)
            textSize = 40f
            isFakeBoldText = true
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x5A, 0x62, 0x70)
            textSize = 24f
        }
        val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0xE4, 0xE8, 0xF0)
            strokeWidth = 1.5f
        }
        val unitTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x2A, 0x30, 0x3B)
            textSize = 24f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val unitTimePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x75, 0x7E, 0x8C)
            textSize = 18f
            textAlign = Paint.Align.CENTER
        }

        // 顶部标题
        canvas.drawText(bundle.semesterName, padX, 58f, titlePaint)
        val firstDay = bundle.weekSettings.weekOneStart
        val weekDateRange = if (firstDay != null) {
            val mon = WeekMath.dateOf(firstDay, weekIndex, 1, bundle.weekSettings.startDay)
            val end = mon.plusDays((dayCount - 1).toLong())
            "第 $weekIndex 周 · ${mon.monthValue}/${mon.dayOfMonth} - ${end.monthValue}/${end.dayOfMonth}"
        } else {
            "第 $weekIndex 周"
        }
        canvas.drawText(weekDateRange, padX, 98f, subPaint)

        val gridLeft = padX + unitColW
        val gridRight = width - padX
        val colW = (gridRight - gridLeft) / dayCount
        val gridTop = headerH + dayHeaderH
        val gridBottom = gridTop + maxUnit * cellH

        // 星期头
        val dayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x20, 0x25, 0x30)
            textSize = 26f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        for (d in 0 until dayCount) {
            val cx = gridLeft + colW * d + colW / 2f
            canvas.drawText(dayLabels[d], cx, headerH + 30f, dayPaint)
            if (firstDay != null) {
                val date = WeekMath.dateOf(firstDay, weekIndex, d + 1, bundle.weekSettings.startDay)
                canvas.drawText("${date.monthValue}/${date.dayOfMonth}", cx, headerH + 56f, unitTimePaint)
            }
        }

        // 横纵网格线与节次
        val byUnit = periods.associateBy { it.indexNo }
        for (u in 0..maxUnit) {
            val y = gridTop + u * cellH
            canvas.drawLine(padX, y, gridRight, y, gridLinePaint)
            if (u < maxUnit) {
                val unitNo = u + 1
                val cx = padX + unitColW / 2f
                val cy = y + cellH / 2f
                canvas.drawText("$unitNo", cx, cy - 8f, unitTitlePaint)
                byUnit[unitNo]?.let { p ->
                    canvas.drawText(p.startText, cx, cy + 16f, unitTimePaint)
                    canvas.drawText(p.endText, cx, cy + 36f, unitTimePaint)
                }
            }
        }
        for (d in 0..dayCount) {
            val x = gridLeft + d * colW
            canvas.drawLine(x, gridTop, x, gridBottom, gridLinePaint)
        }

        // 绘制课程块
        val sessions = ScheduleExporter.filterSessions(bundle.sessions, options)
            .filter { it.weekIndex == weekIndex && it.weekday in 1..dayCount && it.startUnit >= 1 }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 21f }
        sessions.forEach { s ->
            val startU = s.startUnit.coerceIn(1, maxUnit)
            val endU = s.endUnit.coerceIn(startU, maxUnit)
            val left = gridLeft + (s.weekday - 1) * colW + 4f
            val right = gridLeft + s.weekday * colW - 4f
            val top = gridTop + (startU - 1) * cellH + 4f
            val bottom = gridTop + endU * cellH - 4f
            val customArgb = parseCourseColorArgb(s.color)
            val (bg, fg) = when {
                customArgb != null -> {
                    val bgInt = customArgb.toInt()
                    val fgInt = if (relativeLuminance(customArgb) >= 0.42) {
                        Color.rgb(0x14, 0x19, 0x23)
                    } else {
                        Color.WHITE
                    }
                    bgInt to fgInt
                }
                s.source == ScheduleRepository.SOURCE_CUSTOM -> customColor
                else -> {
                    val key = s.courseCode.ifBlank { s.courseName }
                    blockPalette[(key.hashCode() and 0x7FFFFFFF) % blockPalette.size]
                }
            }
            bgPaint.color = bg
            canvas.drawRoundRect(RectF(left, top, right, bottom), 14f, 14f, bgPaint)

            val label = buildString {
                append(s.courseName)
                val room = s.roomText?.trim().orEmpty()
                if (room.isNotEmpty()) append("\n@").append(room)
                val teacher = s.teacherName?.trim().orEmpty()
                if (teacher.isNotEmpty() && endU - startU >= 1) append("\n").append(teacher)
            }
            textPaint.color = fg
            val innerW = (right - left - 14f).toInt().coerceAtLeast(24)
            val layout = StaticLayout.Builder.obtain(label, 0, label.length, textPaint, innerW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1f)
                .build()
            canvas.save()
            canvas.clipRect(left + 7f, top + 7f, right - 7f, bottom - 7f)
            canvas.translate(left + 7f, top + 7f)
            layout.draw(canvas)
            canvas.restore()
        }

        // 页脚
        val exportTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(WhpuCalendar.zone)
            .format(bundle.exportedAt)
        canvas.drawText("WHPU Pocket 导出 · $exportTime", padX, height - 22f, subPaint)
        return bitmap
    }
}
