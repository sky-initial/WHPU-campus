package com.zzupocket.app.ui.grades

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.zzupocket.app.data.whpu.GradeFilter
import com.zzupocket.app.data.whpu.GradeGpaSummary
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.WhpuGradeGpaCalculator
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * 将成绩总汇渲染为清晰高分 PNG 长图，支持单学期或多学期汇总导出。
 */
object GradeSummaryImageRenderer {

    private const val WIDTH = 1080
    private const val PAD = 48f
    private const val HEADER_H = 148f
    private const val KPI_H = 152f
    private const val TERM_HEADER_H = 66f
    private const val TABLE_HEAD_H = 50f
    private const val ROW_H = 64f
    private const val FOOTER_H = 74f

    private val timeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(WhpuCalendar.zone)

    fun renderPng(
        summary: GradeGpaSummary,
        scopeLabel: String,
        filter: GradeFilter,
        now: Instant = Instant.now(),
    ): ByteArray {
        val termBlocksHeight = summary.terms.sumOf { term ->
            val rows = term.rows.size.coerceAtLeast(1)
            (TERM_HEADER_H + TABLE_HEAD_H + rows * ROW_H + 28f).toDouble()
        }.toFloat()

        val totalHeight = (PAD + HEADER_H + 20f + KPI_H + 28f + termBlocksHeight + FOOTER_H + PAD)
            .toInt()
            .coerceIn(720, 14_000)

        val bitmap = Bitmap.createBitmap(WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#F7F8FA"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#182230")
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5C6B7A")
            textSize = 24f
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E3E8EF")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val accentCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F5E4B")
            style = Paint.Style.FILL
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5EFE6")
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        val termTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#182230")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val termSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F5E4B")
            textSize = 22f
            textAlign = Paint.Align.RIGHT
        }
        val colHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#667085")
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D2939")
            textSize = 23f
        }
        val cellMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#667085")
            textSize = 18f
        }
        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F5E4B")
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val failScorePaint = Paint(scorePaint).apply {
            color = Color.parseColor("#C62828")
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EEF2F6")
            strokeWidth = 1.5f
        }
        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FAFBFD")
        }

        var y = PAD
        // Header
        canvas.drawText("WHPU 成绩总汇", PAD, y + 52f, titlePaint)
        canvas.drawText(
            "$scopeLabel  ·  ${filter.label}",
            PAD,
            y + 98f,
            subtitlePaint,
        )
        canvas.drawText(
            "导出于 ${timeFmt.format(now)}（北京时间）",
            PAD,
            y + 132f,
            cellMutedPaint,
        )
        y += HEADER_H + 20f

        // Hero KPI Banner
        val kpiRect = RectF(PAD, y, WIDTH - PAD, y + KPI_H)
        canvas.drawRoundRect(kpiRect, 24f, 24f, accentCardPaint)
        val kpis = listOf(
            WhpuGradeGpaCalculator.formatGpa(summary.gpa, 2) to "平均学分绩点",
            WhpuGradeGpaCalculator.formatScore(summary.weightedAverageScore) to "加权平均分",
            WhpuGradeGpaCalculator.formatCredits(summary.totalCredits) to "已计学分",
            "${summary.countedCourseCount}/${summary.courseCount}" to "计入课程",
        )
        val colW = (WIDTH - PAD * 2) / kpis.size
        kpis.forEachIndexed { idx, (value, label) ->
            val cx = PAD + colW * idx + colW / 2f
            canvas.drawText(value, cx, y + 76f, kpiValuePaint)
            canvas.drawText(label, cx, y + 118f, kpiLabelPaint)
        }
        y += KPI_H + 28f

        // Column X positions inside card
        val cardLeft = PAD
        val cardRight = WIDTH - PAD
        val colNameX = cardLeft + 24f
        val colCreditX = cardRight - 270f
        val colGpX = cardRight - 155f
        val colScoreX = cardRight - 24f

        val rightCellPaint = Paint(cellPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightHeadPaint = Paint(colHeadPaint).apply { textAlign = Paint.Align.RIGHT }

        for (term in summary.terms) {
            val rowCount = term.rows.size.coerceAtLeast(1)
            val blockH = TERM_HEADER_H + TABLE_HEAD_H + rowCount * ROW_H + 12f
            if (y + blockH > totalHeight - FOOTER_H) break

            val rect = RectF(cardLeft, y, cardRight, y + blockH)
            canvas.drawRoundRect(rect, 20f, 20f, cardPaint)
            canvas.drawRoundRect(rect, 20f, 20f, borderPaint)

            // Term title bar
            canvas.drawText(term.termLabel, colNameX, y + 43f, termTitlePaint)
            val termStat = "GPA ${WhpuGradeGpaCalculator.formatGpa(term.gpa, 2)} · " +
                "${WhpuGradeGpaCalculator.formatCredits(term.totalCredits)}学分"
            canvas.drawText(termStat, colScoreX, y + 42f, termSubPaint)
            y += TERM_HEADER_H

            // Table header
            canvas.drawLine(cardLeft + 16f, y, cardRight - 16f, y, dividerPaint)
            canvas.drawText("课程名称", colNameX, y + 34f, colHeadPaint)
            canvas.drawText("学分", colCreditX, y + 34f, rightHeadPaint)
            canvas.drawText("绩点", colGpX, y + 34f, rightHeadPaint)
            canvas.drawText("成绩", colScoreX, y + 34f, rightHeadPaint)
            y += TABLE_HEAD_H
            canvas.drawLine(cardLeft + 16f, y, cardRight - 16f, y, dividerPaint)

            if (term.rows.isEmpty()) {
                canvas.drawText("暂无符合条件的成绩", colNameX, y + 40f, cellMutedPaint)
                y += ROW_H
            } else {
                term.rows.forEachIndexed { idx, row ->
                    if (idx % 2 == 1) {
                        canvas.drawRect(cardLeft + 2f, y, cardRight - 2f, y + ROW_H, stripePaint)
                    }
                    val g = row.grade
                    val displayName = ellipsize(g.courseName, cellPaint, colCreditX - colNameX - 48f)
                    canvas.drawText(displayName, colNameX, y + 29f, cellPaint)
                    val meta = listOfNotNull(
                        g.courseNature?.takeIf { it.isNotBlank() },
                        g.examType?.takeIf { it.isNotBlank() && it != "正常考试" },
                        if (row.isVoided) "已作废" else row.statusBadgeLabel(),
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        canvas.drawText(
                            ellipsize(meta, cellMutedPaint, colCreditX - colNameX - 48f),
                            colNameX,
                            y + 52f,
                            cellMutedPaint,
                        )
                    }
                    canvas.drawText(g.credits ?: "—", colCreditX, y + 40f, rightCellPaint)
                    val gpText = g.gradePoint
                        ?: row.gradePoint?.let { WhpuGradeGpaCalculator.formatGpa(it, 2) }
                        ?: "—"
                    canvas.drawText(gpText, colGpX, y + 40f, rightCellPaint)
                    canvas.drawText(
                        g.grade ?: "—",
                        colScoreX,
                        y + 40f,
                        if (row.isFailed) failScorePaint else scorePaint,
                    )
                    y += ROW_H
                    if (idx < term.rows.lastIndex) {
                        canvas.drawLine(cardLeft + 20f, y, cardRight - 20f, y, dividerPaint)
                    }
                }
            }
            y += 28f
        }

        // Footer
        val footerPaint = Paint(cellMutedPaint).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(
            "由 WHPU Pocket 本地统计生成 · 仅供参考，最终以学校教务成绩单为准",
            WIDTH / 2f,
            (totalHeight - PAD / 2f).coerceAtLeast(y + 36f),
            footerPaint,
        )

        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }
}
