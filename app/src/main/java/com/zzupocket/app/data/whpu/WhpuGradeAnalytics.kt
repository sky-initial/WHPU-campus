package com.zzupocket.app.data.whpu

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class GradeFilter(val label: String) {
    ALL("全部课程"),
    REQUIRED_ONLY("仅必修"),
    EXCLUDE_GENERAL_ELECTIVE("不含通识/公选"),
}

enum class GradeExportFormat(
    val label: String,
    val description: String,
    val extension: String,
    val mimeType: String,
) {
    CSV(
        label = "表格 CSV（Excel / WPS）",
        description = "UTF-8 带 BOM 编码，Excel / WPS 直接打开不乱码，含 GPA 汇总与全课程明细。",
        extension = "csv",
        mimeType = "text/csv",
    ),
    PNG(
        label = "成绩总汇长图（.png）",
        description = "生成清晰卡片长图，包含平均学分绩点、分学期汇总与课程成绩单，适合保存分享。",
        extension = "png",
        mimeType = "image/png",
    ),
    TXT(
        label = "文本报告（.txt）",
        description = "纯文本排版汇总，便于直接阅读、归档或粘贴发送。",
        extension = "txt",
        mimeType = "text/plain",
    ),
    JSON(
        label = "结构化备份（.json）",
        description = "保留全部字段与统计结果，适合二次统计或长期备份。",
        extension = "json",
        mimeType = "application/json",
    ),
}

data class ResolvedGradeRow(
    val term: WhpuTerm,
    val grade: WhpuGrade,
    val credits: Double?,
    val gradePoint: Double?,
    val creditGradePoint: Double?,
    val numericScore: Double?,
    val isVoided: Boolean,
    val isFailed: Boolean,
) {
    val countableForGpa: Boolean get() = !isVoided && credits != null && credits > 0.0 && creditGradePoint != null
    val countableForScore: Boolean get() = !isVoided && credits != null && credits > 0.0 && numericScore != null
}

data class TermGpaSummary(
    val term: WhpuTerm,
    val termLabel: String,
    val gpa: Double?,
    val weightedAverageScore: Double?,
    val totalCredits: Double,
    val passedCredits: Double,
    val totalCreditGradePoints: Double,
    val courseCount: Int,
    val countedCourseCount: Int,
    val skippedCourseCount: Int,
    val failedCourseCount: Int,
    val rows: List<ResolvedGradeRow>,
)

data class GradeGpaSummary(
    val gpa: Double?,
    val weightedAverageScore: Double?,
    val totalCredits: Double,
    val passedCredits: Double,
    val totalCreditGradePoints: Double,
    val courseCount: Int,
    val countedCourseCount: Int,
    val skippedCourseCount: Int,
    val failedCourseCount: Int,
    val terms: List<TermGpaSummary>,
)

/**
 * 武汉轻工大学平均学分绩点（GPA）与加权平均分纯函数计算引擎。
 *
 * 计算口径：
 * - 优先直接使用教务系统下发的 `xfjd`（学分绩点）与 `jd`（绩点），与教务成绩单严格一致；
 * - 若个别课程未下发 `jd`/`xfjd`，按标准五分制/百分制规则自动折算兜底；
 * - 自动跳过 `cjsfzf == "是"`（作废成绩）以及学分 ≤ 0 或无有效成绩/绩点的课程，并在统计中标明跳过门数。
 */
object WhpuGradeGpaCalculator {

    fun termLabel(term: WhpuTerm): String =
        "${term.year}-${term.year + 1} 第${if (term.code == "3") "一" else "二"}学期"

    fun matchesFilter(grade: WhpuGrade, filter: GradeFilter): Boolean {
        val nature = grade.courseNature?.trim().orEmpty()
        return when (filter) {
            GradeFilter.ALL -> true
            GradeFilter.REQUIRED_ONLY -> nature.contains("必修")
            GradeFilter.EXCLUDE_GENERAL_ELECTIVE ->
                !nature.contains("通识") && !nature.contains("公选") && !nature.contains("任选")
        }
    }

    fun resolveRow(term: WhpuTerm, grade: WhpuGrade): ResolvedGradeRow {
        val voided = grade.voided?.trim() == "是"
        val credits = parsePositiveDouble(grade.credits)
        val numericScore = parseNumericScore(grade.grade)

        val officialGp = parseDouble(grade.gradePoint)
        val officialCgp = parseDouble(grade.creditGradePoint)

        val resolvedGp: Double? = when {
            officialGp != null -> officialGp
            officialCgp != null && credits != null && credits > 0.0 -> officialCgp / credits
            else -> fallbackGradePoint(grade.grade, numericScore)
        }
        val resolvedCgp: Double? = when {
            officialCgp != null -> officialCgp
            credits != null && resolvedGp != null -> credits * resolvedGp
            else -> null
        }
        val failed = !voided && isFailedGrade(grade.grade, numericScore, resolvedGp)

        return ResolvedGradeRow(
            term = term,
            grade = grade,
            credits = credits,
            gradePoint = resolvedGp,
            creditGradePoint = resolvedCgp,
            numericScore = numericScore,
            isVoided = voided,
            isFailed = failed,
        )
    }

    fun calculate(
        snapshots: List<WhpuGradesSnapshot>,
        filter: GradeFilter = GradeFilter.ALL,
    ): GradeGpaSummary {
        val sortedSnapshots = snapshots.sortedWith(
            compareBy<WhpuGradesSnapshot> { it.term.year }.thenBy { if (it.term.code == "3") 1 else 2 },
        )
        val termSummaries = sortedSnapshots.map { snap ->
            val filtered = snap.grades.filter { matchesFilter(it, filter) }
            summarizeTerm(snap.term, filtered.map { resolveRow(snap.term, it) })
        }
        val allRows = termSummaries.flatMap { it.rows }
        val agg = summarizeRows(allRows)
        return GradeGpaSummary(
            gpa = agg.gpa,
            weightedAverageScore = agg.weightedAvg,
            totalCredits = agg.totalCredits,
            passedCredits = agg.passedCredits,
            totalCreditGradePoints = agg.totalCgp,
            courseCount = allRows.size,
            countedCourseCount = agg.countedCount,
            skippedCourseCount = allRows.size - agg.countedCount,
            failedCourseCount = agg.failedCount,
            terms = termSummaries,
        )
    }

    private data class Aggregate(
        val gpa: Double?,
        val weightedAvg: Double?,
        val totalCredits: Double,
        val passedCredits: Double,
        val totalCgp: Double,
        val countedCount: Int,
        val failedCount: Int,
    )

    private fun summarizeTerm(term: WhpuTerm, rows: List<ResolvedGradeRow>): TermGpaSummary {
        val agg = summarizeRows(rows)
        return TermGpaSummary(
            term = term,
            termLabel = termLabel(term),
            gpa = agg.gpa,
            weightedAverageScore = agg.weightedAvg,
            totalCredits = agg.totalCredits,
            passedCredits = agg.passedCredits,
            totalCreditGradePoints = agg.totalCgp,
            courseCount = rows.size,
            countedCourseCount = agg.countedCount,
            skippedCourseCount = rows.size - agg.countedCount,
            failedCourseCount = agg.failedCount,
            rows = rows,
        )
    }

    private fun summarizeRows(rows: List<ResolvedGradeRow>): Aggregate {
        var totalCredits = 0.0
        var passedCredits = 0.0
        var totalCgp = 0.0
        var countedCount = 0
        var failedCount = 0

        var scoreCredits = 0.0
        var scoreWeightedSum = 0.0

        for (row in rows) {
            if (row.isFailed) failedCount++
            if (row.countableForGpa) {
                val cr = row.credits!!
                totalCredits += cr
                totalCgp += row.creditGradePoint!!
                countedCount++
                if (!row.isFailed) passedCredits += cr
            }
            if (row.countableForScore) {
                val cr = row.credits!!
                scoreCredits += cr
                scoreWeightedSum += cr * row.numericScore!!
            }
        }
        val gpa = if (totalCredits > 0.0) totalCgp / totalCredits else null
        val weightedAvg = if (scoreCredits > 0.0) scoreWeightedSum / scoreCredits else null
        return Aggregate(
            gpa = gpa,
            weightedAvg = weightedAvg,
            totalCredits = totalCredits,
            passedCredits = passedCredits,
            totalCgp = totalCgp,
            countedCount = countedCount,
            failedCount = failedCount,
        )
    }

    internal fun parseNumericScore(raw: String?): Double? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        text.toDoubleOrNull()?.let { return it }
        return when (text) {
            "优秀", "优" -> 95.0
            "良好", "良" -> 85.0
            "中等", "中" -> 75.0
            "及格", "合格", "通过" -> 65.0
            "不及格", "不合格", "不通过", "缺考", "旷考", "作弊" -> 0.0
            else -> null
        }
    }

    private fun fallbackGradePoint(rawGrade: String?, numericScore: Double?): Double? {
        val text = rawGrade?.trim().orEmpty()
        if (text.isEmpty()) return null
        when (text) {
            "优秀", "优" -> return 4.5
            "良好", "良" -> return 3.5
            "中等", "中" -> return 2.5
            "及格" -> return 1.5
            "合格", "通过" -> return 2.5
            "不及格", "不合格", "不通过", "缺考", "旷考", "作弊" -> return 0.0
        }
        val score = numericScore ?: return null
        return if (score < 60.0) 0.0 else ((score - 50.0) / 10.0).coerceAtLeast(0.0)
    }

    private fun isFailedGrade(rawGrade: String?, numericScore: Double?, gp: Double?): Boolean {
        val text = rawGrade?.trim().orEmpty()
        if (text in setOf("不及格", "不合格", "不通过", "缺考", "旷考", "作弊")) return true
        if (numericScore != null && numericScore < 60.0) return true
        if (gp != null && gp <= 0.0 && text.isNotEmpty() && text !in setOf("合格", "通过", "免修")) return true
        return false
    }

    private fun parseDouble(raw: String?): Double? = raw?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

    private fun parsePositiveDouble(raw: String?): Double? =
        parseDouble(raw)?.takeIf { it > 0.0 }

    fun formatGpa(value: Double?, digits: Int = 2): String =
        value?.let { String.format(Locale.US, "%.${digits}f", it) } ?: "—"

    fun formatScore(value: Double?): String =
        value?.let { String.format(Locale.US, "%.1f", it) } ?: "—"

    fun formatCredits(value: Double): String =
        if (value == value.toLong().toDouble()) "${value.toLong()}" else String.format(Locale.US, "%.1f", value)
}

@Serializable
private data class GradeExportPayload(
    val exportedAt: String,
    val scopeLabel: String,
    val filter: String,
    val gpa: Double?,
    val weightedAverageScore: Double?,
    val totalCredits: Double,
    val passedCredits: Double,
    val totalCreditGradePoints: Double,
    val courseCount: Int,
    val countedCourseCount: Int,
    val failedCourseCount: Int,
    val terms: List<GradeExportTermPayload>,
)

@Serializable
private data class GradeExportTermPayload(
    val termLabel: String,
    val year: Int,
    val code: String,
    val gpa: Double?,
    val weightedAverageScore: Double?,
    val totalCredits: Double,
    val courseCount: Int,
    val grades: List<WhpuGrade>,
)

/** 成绩总汇导出（CSV / TXT / JSON） */
object WhpuGradeExporter {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(WhpuCalendar.zone)

    fun suggestedFileName(
        summary: GradeGpaSummary,
        scopeLabel: String,
        format: GradeExportFormat,
    ): String {
        val safeScope = scopeLabel.replace(Regex("[^\\u4E00-\\u9FA5A-Za-z0-9._-]"), "_")
            .trim('_').ifBlank { "成绩总汇" }
        val prefix = if (summary.terms.size == 1) safeScope else "WHPU_成绩总汇_${summary.terms.size}学期"
        return "$prefix.${format.extension}"
    }

    /** 生成 UTF-8（带 BOM）CSV，Excel / WPS 直接双击打开中文不乱码 */
    fun toCsv(
        summary: GradeGpaSummary,
        scopeLabel: String,
        filter: GradeFilter,
        now: Instant = Instant.now(),
    ): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine("WHPU 成绩总汇,${csvCell(scopeLabel)}")
        sb.appendLine("筛选口径,${csvCell(filter.label)}")
        sb.appendLine("导出时间,${csvCell(timeFormatter.format(now))}（北京时间）")
        sb.appendLine(
            "平均学分绩点(GPA),${WhpuGradeGpaCalculator.formatGpa(summary.gpa, 4)}," +
                "加权平均分,${WhpuGradeGpaCalculator.formatScore(summary.weightedAverageScore)}," +
                "已计学分,${WhpuGradeGpaCalculator.formatCredits(summary.totalCredits)}," +
                "通过学分,${WhpuGradeGpaCalculator.formatCredits(summary.passedCredits)}," +
                "课程总数,${summary.courseCount},计入GPA门数,${summary.countedCourseCount},不及格门数,${summary.failedCourseCount}",
        )
        sb.appendLine()
        if (summary.terms.size > 1) {
            sb.appendLine("分学期统计")
            sb.appendLine("学期,平均学分绩点(GPA),加权平均分,已计学分,通过学分,课程门数")
            summary.terms.forEach { t ->
                sb.appendLine(
                    listOf(
                        t.termLabel,
                        WhpuGradeGpaCalculator.formatGpa(t.gpa, 4),
                        WhpuGradeGpaCalculator.formatScore(t.weightedAverageScore),
                        WhpuGradeGpaCalculator.formatCredits(t.totalCredits),
                        WhpuGradeGpaCalculator.formatCredits(t.passedCredits),
                        t.courseCount.toString(),
                    ).joinToString(",") { csvCell(it) },
                )
            }
            sb.appendLine()
        }
        sb.appendLine("学期,课程名称,课程代码,成绩,学分,绩点,学分绩点,课程性质,成绩性质,考核方式,备注,作废")
        summary.terms.forEach { term ->
            term.rows.forEach { row ->
                val g = row.grade
                sb.appendLine(
                    listOf(
                        term.termLabel,
                        g.courseName,
                        g.courseCode.orEmpty(),
                        g.grade.orEmpty(),
                        g.credits.orEmpty(),
                        g.gradePoint ?: row.gradePoint?.let { WhpuGradeGpaCalculator.formatGpa(it, 2) }.orEmpty(),
                        g.creditGradePoint ?: row.creditGradePoint?.let { WhpuGradeGpaCalculator.formatGpa(it, 2) }.orEmpty(),
                        g.courseNature.orEmpty(),
                        g.examType.orEmpty(),
                        g.assessment.orEmpty(),
                        g.remark.orEmpty(),
                        g.voided.orEmpty(),
                    ).joinToString(",") { csvCell(it) },
                )
            }
        }
        return sb.toString()
    }

    /** 生成适合阅读或直接复制到聊天软件的纯文本汇总报告 */
    fun toPlainText(
        summary: GradeGpaSummary,
        scopeLabel: String,
        filter: GradeFilter,
        now: Instant = Instant.now(),
    ): String {
        val sb = StringBuilder()
        sb.appendLine("【WHPU 成绩总汇】$scopeLabel")
        sb.appendLine("筛选口径：${filter.label}  |  导出时间：${timeFormatter.format(now)}")
        sb.appendLine(
            "平均学分绩点（GPA）：${WhpuGradeGpaCalculator.formatGpa(summary.gpa, 4)}" +
                "  |  加权平均分：${WhpuGradeGpaCalculator.formatScore(summary.weightedAverageScore)}",
        )
        sb.appendLine(
            "已计学分：${WhpuGradeGpaCalculator.formatCredits(summary.totalCredits)}" +
                "（通过 ${WhpuGradeGpaCalculator.formatCredits(summary.passedCredits)}）" +
                "  |  共 ${summary.courseCount} 门（计入 ${summary.countedCourseCount} 门" +
                (if (summary.failedCourseCount > 0) "，不及格 ${summary.failedCourseCount} 门" else "") + "）",
        )
        summary.terms.forEach { term ->
            sb.appendLine()
            sb.appendLine(
                "━━ ${term.termLabel}（GPA ${WhpuGradeGpaCalculator.formatGpa(term.gpa, 2)} · " +
                    "加权 ${WhpuGradeGpaCalculator.formatScore(term.weightedAverageScore)} · " +
                    "${WhpuGradeGpaCalculator.formatCredits(term.totalCredits)}学分）━━",
            )
            if (term.rows.isEmpty()) {
                sb.appendLine("  （无符合条件的成绩）")
            } else {
                term.rows.forEachIndexed { idx, row ->
                    val g = row.grade
                    val gp = g.gradePoint ?: row.gradePoint?.let { WhpuGradeGpaCalculator.formatGpa(it, 2) } ?: "—"
                    val nature = g.courseNature?.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                    val voidMark = if (row.isVoided) "（已作废）" else ""
                    sb.appendLine(
                        "  ${idx + 1}. ${g.courseName}$nature$voidMark  " +
                            "成绩：${g.grade ?: "—"}  学分：${g.credits ?: "—"}  绩点：$gp",
                    )
                }
            }
        }
        return sb.toString()
    }

    fun toJson(
        summary: GradeGpaSummary,
        scopeLabel: String,
        filter: GradeFilter,
        now: Instant = Instant.now(),
    ): String {
        val payload = GradeExportPayload(
            exportedAt = timeFormatter.format(now),
            scopeLabel = scopeLabel,
            filter = filter.label,
            gpa = summary.gpa,
            weightedAverageScore = summary.weightedAverageScore,
            totalCredits = summary.totalCredits,
            passedCredits = summary.passedCredits,
            totalCreditGradePoints = summary.totalCreditGradePoints,
            courseCount = summary.courseCount,
            countedCourseCount = summary.countedCourseCount,
            failedCourseCount = summary.failedCourseCount,
            terms = summary.terms.map { t ->
                GradeExportTermPayload(
                    termLabel = t.termLabel,
                    year = t.term.year,
                    code = t.term.code,
                    gpa = t.gpa,
                    weightedAverageScore = t.weightedAverageScore,
                    totalCredits = t.totalCredits,
                    courseCount = t.courseCount,
                    grades = t.rows.map { it.grade },
                )
            },
        )
        return json.encodeToString(payload)
    }

    private fun csvCell(raw: String): String {
        val needsQuote = raw.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuote) "\"${raw.replace("\"", "\"\"")}\"" else raw
    }
}
