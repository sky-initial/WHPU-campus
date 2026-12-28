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

enum class GradeRowDedupRole {
    /** 正常计入（单学期与总汇均采纳） */
    PRIMARY,
    /** 首修首次考试：计入首修学期，总汇已被后续更高/通过成绩替代 */
    FIRST_ATTEMPT_SUPERSEDED,
    /** 同学期重复考试（如补考通过）：分学期不重复计入，总汇采纳 */
    SAME_TERM_REPEAT_OVERALL_BEST,
    /** 同学期重复考试（如未通过补考）：分学期与总汇均不重复计入 */
    SAME_TERM_REPEAT_EXCLUDED,
    /** 跨学期重修/后续考试：分学期不重复计入，总汇采纳 */
    LATER_TERM_REPEAT_OVERALL_BEST,
    /** 跨学期重修/后续考试：分学期与总汇均不重复计入 */
    LATER_TERM_REPEAT_EXCLUDED,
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
    val hasPublishedGrade: Boolean = !grade.grade.isNullOrBlank(),
    val dedupRole: GradeRowDedupRole = GradeRowDedupRole.PRIMARY,
    val countedInTermGpa: Boolean = !isVoided && hasPublishedGrade && credits != null && credits > 0.0 && creditGradePoint != null,
    val countedInOverallGpa: Boolean = !isVoided && hasPublishedGrade && credits != null && credits > 0.0 && creditGradePoint != null,
    val passedByLaterAttempt: Boolean = false,
    val laterPassExamType: String? = null,
) {
    val countableForGpa: Boolean get() = !isVoided && hasPublishedGrade && credits != null && credits > 0.0 && creditGradePoint != null
    val countableForScore: Boolean get() = !isVoided && hasPublishedGrade && credits != null && credits > 0.0 && numericScore != null
    val isDuplicateInTerm: Boolean
        get() = dedupRole == GradeRowDedupRole.SAME_TERM_REPEAT_OVERALL_BEST ||
            dedupRole == GradeRowDedupRole.SAME_TERM_REPEAT_EXCLUDED ||
            dedupRole == GradeRowDedupRole.LATER_TERM_REPEAT_OVERALL_BEST ||
            dedupRole == GradeRowDedupRole.LATER_TERM_REPEAT_EXCLUDED
    val isDuplicateInOverall: Boolean
        get() = dedupRole == GradeRowDedupRole.FIRST_ATTEMPT_SUPERSEDED ||
            dedupRole == GradeRowDedupRole.SAME_TERM_REPEAT_EXCLUDED ||
            dedupRole == GradeRowDedupRole.LATER_TERM_REPEAT_EXCLUDED

    fun statusBadgeLabel(): String? = when {
        isVoided -> null
        dedupRole == GradeRowDedupRole.PRIMARY -> null
        dedupRole == GradeRowDedupRole.FIRST_ATTEMPT_SUPERSEDED ->
            if (passedByLaterAttempt) "已通过（${WhpuGradeGpaCalculator.shortExamLabel(laterPassExamType)}）"
            else "总汇已取更高成绩"
        dedupRole == GradeRowDedupRole.SAME_TERM_REPEAT_OVERALL_BEST -> "总汇采纳 · 分学期不重复计"
        dedupRole == GradeRowDedupRole.LATER_TERM_REPEAT_OVERALL_BEST -> "总汇采纳 · 本学期不重复计"
        dedupRole == GradeRowDedupRole.SAME_TERM_REPEAT_EXCLUDED ||
            dedupRole == GradeRowDedupRole.LATER_TERM_REPEAT_EXCLUDED -> "不重复计入"
        else -> null
    }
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
    val deduplicatedRecordCount: Int = 0,
    val passedLaterCourseCount: Int = 0,
    val rows: List<ResolvedGradeRow>,
)

data class ResolvedMaxGpa(
    val maxGpa: Double,
    val isCustom: Boolean,
    val inferredFromGrades: Boolean,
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
    val deduplicatedRecordCount: Int = 0,
    val passedLaterCourseCount: Int = 0,
    val terms: List<TermGpaSummary>,
)

/**
 * 武汉轻工大学平均学分绩点（GPA）与加权平均分纯函数计算引擎。
 *
 * 计算口径：
 * - 优先直接使用教务系统下发的 `xfjd`（学分绩点）与 `jd`（绩点），与教务成绩单严格一致；
 * - 若个别课程未下发 `jd`/`xfjd`，按标准五分制/百分制规则自动折算兜底；
 * - 自动跳过 `cjsfzf == "是"`（作废成绩）、成绩文本为空（未出分）以及学分 ≤ 0 或无有效绩点的课程；
 * - 同一门课（优先按课程代码 `kch`，无代码时按课名）自动去重：
 *   - 总汇统计：每门课仅计 1 次，优先采用通过/最高有效成绩；
 *   - 分学期统计（口径 2B）：仅计入首修学期的首次考试成绩，并标注后续补考/重修已通过；后续补考/重修保留考试记录，分学期不重复计算；
 * - 全部学期总汇自动跳过 0 门课的未出分空学期。
 */
object WhpuGradeGpaCalculator {

    const val DEFAULT_MAX_GPA: Double = 5.0
    const val MIN_MAX_GPA: Double = 1.0
    const val MAX_MAX_GPA: Double = 10.0

    /**
     * 基于已缓存的教务官方成绩记录自动推断满绩点制式（4.0 / 4.5 / 5.0 等）。
     *
     * 仅使用教务明确下发的官方 `jd`（绩点），避免用兜底规则自证循环：
     * - 若任意有效课程官方绩点 > 4.5，直接确认 5.0 制（若超过 5.0 则向上取 0.5 档）；
     * - 否则检查百分制成绩（纯数字 60~100）与官方绩点的对应关系：
     *   - 符合武汉轻工大学五分制 `jd ≈ (score - 50) / 10`（允许 ±0.08 误差）→ 返回 5.0；
     *   - 若 90 分以上明显封顶 4.0 且不符合五分制 → 返回 4.0；
     *   - 若出现 4.05~4.55 且 95 分以上封顶 4.5 → 返回 4.5；
     * - 样本不足时返回 null，由调用方兜底 [DEFAULT_MAX_GPA]（5.0）。
     */
    fun inferMaxGpa(snapshots: List<WhpuGradesSnapshot>): Double? {
        val validGrades = snapshots
            .asSequence()
            .flatMap { it.grades.asSequence() }
            .filter { it.voided?.trim() != "是" && !it.grade.isNullOrBlank() }
            .toList()
        if (validGrades.isEmpty()) return null

        val officialGps = validGrades.mapNotNull { g ->
            parseDouble(g.gradePoint)?.takeIf { it > 0.0 }
        }
        if (officialGps.isEmpty()) return null

        val highestGp = officialGps.max()
        if (highestGp > 5.0 + 1e-6) {
            return (kotlin.math.ceil(highestGp * 2.0) / 2.0).coerceAtMost(MAX_MAX_GPA)
        }
        if (highestGp > 4.5 + 1e-6) {
            return 5.0
        }

        // 只取原始就是纯数字（60..100）的百分制课程与官方绩点配对
        val numericPairs = validGrades.mapNotNull { g ->
            val score = g.grade?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 60.0..100.0 }
                ?: return@mapNotNull null
            val gp = parseDouble(g.gradePoint)?.takeIf { it > 0.0 } ?: return@mapNotNull null
            score to gp
        }
        if (numericPairs.isEmpty()) return null

        var fiveScaleMatches = 0
        var fourCapMatches = 0
        var fourHalfCapMatches = 0
        for ((score, gp) in numericPairs) {
            val expectedFive = (score - 50.0) / 10.0
            if (kotlin.math.abs(gp - expectedFive) <= 0.08) {
                fiveScaleMatches++
            }
            if (score >= 92.0 && gp in 3.95..4.05) {
                fourCapMatches++
            } else if (score in 85.0..89.9 && gp in 3.65..3.85 && kotlin.math.abs(gp - expectedFive) > 0.12) {
                fourCapMatches++
            }
            if (score >= 96.0 && gp in 4.45..4.55) {
                fourHalfCapMatches++
            }
        }

        if (fourCapMatches > 0 && fourCapMatches >= fiveScaleMatches && highestGp <= 4.05) {
            return 4.0
        }
        if (fourHalfCapMatches > 0 && fiveScaleMatches == 0 && highestGp <= 4.55) {
            return 4.5
        }
        if (fiveScaleMatches > 0 && fiveScaleMatches * 2 >= numericPairs.size) {
            return 5.0
        }
        return null
    }

    /** 解析最终生效的满绩点：优先用户手动纠错 → 教务成绩自动匹配 → 默认 5.0。 */
    fun resolveMaxGpa(
        snapshots: List<WhpuGradesSnapshot>,
        overrideMaxGpa: Double? = null,
    ): ResolvedMaxGpa {
        val custom = overrideMaxGpa?.takeIf { it.isFinite() && it in MIN_MAX_GPA..MAX_MAX_GPA }
        if (custom != null) {
            return ResolvedMaxGpa(maxGpa = custom, isCustom = true, inferredFromGrades = false)
        }
        val inferred = inferMaxGpa(snapshots)
        return if (inferred != null) {
            ResolvedMaxGpa(maxGpa = inferred, isCustom = false, inferredFromGrades = true)
        } else {
            ResolvedMaxGpa(maxGpa = DEFAULT_MAX_GPA, isCustom = false, inferredFromGrades = false)
        }
    }

    fun formatMaxGpa(value: Double): String = String.format(Locale.US, "%.1f", value)

    fun termLabel(term: WhpuTerm): String =
        "${term.year}-${term.year + 1} 第${if (term.code == "3") "一" else "二"}学期"

    fun courseKey(grade: WhpuGrade): String =
        grade.courseCode?.trim()?.takeIf { it.isNotEmpty() } ?: grade.courseName.trim()

    internal fun shortExamLabel(examType: String?): String {
        val text = examType?.trim().orEmpty()
        return when {
            text.contains("重修") -> "重修"
            text.contains("补考") -> "补考"
            text.contains("清考") -> "清考"
            text.contains("缓考") -> "缓考"
            else -> "后续考试"
        }
    }

    internal fun examTypeRank(examType: String?): Int {
        val text = examType?.trim().orEmpty()
        if (text.isEmpty() || text.contains("正常")) return 0
        if (text.contains("缓考")) return 1
        if (text.contains("补考")) {
            return when {
                text.contains("一") || text.contains("1") -> 2
                text.contains("二") || text.contains("2") -> 3
                text.contains("三") || text.contains("3") -> 4
                else -> 5
            }
        }
        if (text.contains("重修")) {
            return when {
                text.contains("一") || text.contains("1") -> 10
                text.contains("二") || text.contains("2") -> 11
                text.contains("三") || text.contains("3") -> 12
                else -> 15
            }
        }
        if (text.contains("清考")) return 20
        return 0
    }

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
        val hasPublishedGrade = !grade.grade.isNullOrBlank()
        val credits = parsePositiveDouble(grade.credits)
        val numericScore = if (hasPublishedGrade) parseNumericScore(grade.grade) else null

        val officialGp = if (hasPublishedGrade) parseDouble(grade.gradePoint) else null
        val officialCgp = if (hasPublishedGrade) parseDouble(grade.creditGradePoint) else null

        val resolvedGp: Double? = when {
            !hasPublishedGrade -> null
            officialGp != null -> officialGp
            officialCgp != null && credits != null && credits > 0.0 -> officialCgp / credits
            else -> fallbackGradePoint(grade.grade, numericScore)
        }
        val resolvedCgp: Double? = when {
            !hasPublishedGrade -> null
            officialCgp != null -> officialCgp
            credits != null && resolvedGp != null -> credits * resolvedGp
            else -> null
        }
        val failed = !voided && hasPublishedGrade && isFailedGrade(grade.grade, numericScore, resolvedGp)

        return ResolvedGradeRow(
            term = term,
            grade = grade,
            credits = credits,
            gradePoint = resolvedGp,
            creditGradePoint = resolvedCgp,
            numericScore = numericScore,
            isVoided = voided,
            isFailed = failed,
            hasPublishedGrade = hasPublishedGrade,
        )
    }

    /**
     * 汇总多学期（或全部已缓存学期）成绩。
     * 自动跳过 0 门课的空学期，并对同一门课跨学期去重（总汇取最高有效成绩，分学期按口径 2B 计入首修首次考试）。
     */
    fun calculate(
        snapshots: List<WhpuGradesSnapshot>,
        filter: GradeFilter = GradeFilter.ALL,
    ): GradeGpaSummary {
        val nonEmptySorted = snapshots
            .filter { it.grades.isNotEmpty() }
            .sortedWith(termSnapshotComparator)
        val resolvedByTerm = annotateDeduplication(nonEmptySorted, filter)
        val termSummaries = nonEmptySorted.map { snap ->
            summarizeTerm(snap.term, resolvedByTerm[snap.term].orEmpty())
        }
        val allRows = termSummaries.flatMap { it.rows }
        val overallRows = allRows.filter { !it.isDuplicateInOverall }
        val deduplicatedCount = allRows.count { it.isDuplicateInOverall }
        val agg = summarizeRows(overallRows)
        return GradeGpaSummary(
            gpa = agg.gpa,
            weightedAverageScore = agg.weightedAvg,
            totalCredits = agg.totalCredits,
            passedCredits = agg.passedCredits,
            totalCreditGradePoints = agg.totalCgp,
            courseCount = overallRows.size,
            countedCourseCount = agg.countedCount,
            skippedCourseCount = overallRows.size - agg.countedCount,
            failedCourseCount = agg.failedCount,
            deduplicatedRecordCount = deduplicatedCount,
            passedLaterCourseCount = 0,
            terms = termSummaries,
        )
    }

    /**
     * 计算指定单个学期的展示与统计结果（结合全部已缓存学期识别跨学期重修/补考关系，口径 2B）。
     * 若目标学期为 0 门课的空学期，保留该空学期的展示（GPA 为 null，学分为 0）。
     */
    fun calculateForTerm(
        target: WhpuGradesSnapshot?,
        allSnapshots: List<WhpuGradesSnapshot>,
        filter: GradeFilter = GradeFilter.ALL,
    ): GradeGpaSummary {
        if (target == null) {
            return GradeGpaSummary(
                gpa = null,
                weightedAverageScore = null,
                totalCredits = 0.0,
                passedCredits = 0.0,
                totalCreditGradePoints = 0.0,
                courseCount = 0,
                countedCourseCount = 0,
                skippedCourseCount = 0,
                failedCourseCount = 0,
                deduplicatedRecordCount = 0,
                passedLaterCourseCount = 0,
                terms = emptyList(),
            )
        }
        if (target.grades.isEmpty()) {
            val emptyTerm = summarizeTerm(target.term, emptyList())
            return GradeGpaSummary(
                gpa = null,
                weightedAverageScore = null,
                totalCredits = 0.0,
                passedCredits = 0.0,
                totalCreditGradePoints = 0.0,
                courseCount = 0,
                countedCourseCount = 0,
                skippedCourseCount = 0,
                failedCourseCount = 0,
                deduplicatedRecordCount = 0,
                passedLaterCourseCount = 0,
                terms = listOf(emptyTerm),
            )
        }
        val mergedContext = (allSnapshots.filter { it.term != target.term } + target)
            .filter { it.grades.isNotEmpty() }
            .sortedWith(termSnapshotComparator)
        val resolvedByTerm = annotateDeduplication(mergedContext, filter)
        val termSummary = summarizeTerm(target.term, resolvedByTerm[target.term].orEmpty())
        return GradeGpaSummary(
            gpa = termSummary.gpa,
            weightedAverageScore = termSummary.weightedAverageScore,
            totalCredits = termSummary.totalCredits,
            passedCredits = termSummary.passedCredits,
            totalCreditGradePoints = termSummary.totalCreditGradePoints,
            courseCount = termSummary.courseCount,
            countedCourseCount = termSummary.countedCourseCount,
            skippedCourseCount = termSummary.skippedCourseCount,
            failedCourseCount = termSummary.failedCourseCount,
            deduplicatedRecordCount = termSummary.deduplicatedRecordCount,
            passedLaterCourseCount = termSummary.passedLaterCourseCount,
            terms = listOf(termSummary),
        )
    }

    private val termSnapshotComparator =
        compareBy<WhpuGradesSnapshot> { it.term.year }.thenBy { if (it.term.code == "3") 1 else 2 }

    private data class IndexedRow(
        val termOrder: Int,
        val rowIndex: Int,
        val row: ResolvedGradeRow,
    )

    private fun annotateDeduplication(
        sortedSnapshots: List<WhpuGradesSnapshot>,
        filter: GradeFilter,
    ): Map<WhpuTerm, List<ResolvedGradeRow>> {
        val rawByTerm = LinkedHashMap<WhpuTerm, MutableList<ResolvedGradeRow>>(sortedSnapshots.size)
        val eligibleGroups = LinkedHashMap<String, MutableList<IndexedRow>>()

        sortedSnapshots.forEachIndexed { termOrder, snap ->
            val filteredRows = snap.grades
                .filter { matchesFilter(it, filter) }
                .map { resolveRow(snap.term, it) }
                .toMutableList()
            rawByTerm[snap.term] = filteredRows
            filteredRows.forEachIndexed { rowIndex, row ->
                if (!row.isVoided && row.hasPublishedGrade) {
                    val key = courseKey(row.grade)
                    eligibleGroups.getOrPut(key) { mutableListOf() }
                        .add(IndexedRow(termOrder, rowIndex, row))
                }
            }
        }

        for ((_, attempts) in eligibleGroups) {
            if (attempts.size <= 1) continue

            val chronological = attempts.sortedWith(
                compareBy<IndexedRow> { it.termOrder }
                    .thenBy { examTypeRank(it.row.grade.examType) }
                    .thenBy { it.rowIndex },
            )
            // 口径 2B：首修首次考试（优先取首修学期内最早的可计入记录）
            val firstTermOrder = chronological.first().termOrder
            val firstTermAttempts = chronological.filter { it.termOrder == firstTermOrder }
            val firstAttempt = firstTermAttempts.firstOrNull { it.row.countableForGpa }
                ?: firstTermAttempts.first()

            // 总汇最佳记录：从首修首次考试出发，仅在更优时替换（通过优于挂科 > 高绩点 > 高分）
            var bestAttempt = firstAttempt
            for (candidate in chronological) {
                if (candidate === bestAttempt) continue
                if (isBetterOverallAttempt(candidate.row, bestAttempt.row)) {
                    bestAttempt = candidate
                }
            }

            val bestPassed = !bestAttempt.row.isFailed && bestAttempt.row.countableForGpa
            val firstPassedLater = firstAttempt.row.isFailed && bestPassed && bestAttempt !== firstAttempt
            val passExamType = if (firstPassedLater) bestAttempt.row.grade.examType else null

            for (entry in attempts) {
                val role = when {
                    entry === firstAttempt && entry === bestAttempt -> GradeRowDedupRole.PRIMARY
                    entry === firstAttempt -> GradeRowDedupRole.FIRST_ATTEMPT_SUPERSEDED
                    entry.termOrder == firstTermOrder && entry === bestAttempt ->
                        GradeRowDedupRole.SAME_TERM_REPEAT_OVERALL_BEST
                    entry.termOrder == firstTermOrder ->
                        GradeRowDedupRole.SAME_TERM_REPEAT_EXCLUDED
                    entry === bestAttempt ->
                        GradeRowDedupRole.LATER_TERM_REPEAT_OVERALL_BEST
                    else ->
                        GradeRowDedupRole.LATER_TERM_REPEAT_EXCLUDED
                }
                val countedInTerm = (entry === firstAttempt) && entry.row.countableForGpa
                val countedInOverall = (entry === bestAttempt) && entry.row.countableForGpa
                val list = rawByTerm[entry.row.term] ?: continue
                list[entry.rowIndex] = entry.row.copy(
                    dedupRole = role,
                    countedInTermGpa = countedInTerm,
                    countedInOverallGpa = countedInOverall,
                    passedByLaterAttempt = (entry === firstAttempt) && firstPassedLater,
                    laterPassExamType = if (entry === firstAttempt) passExamType else null,
                )
            }
        }

        return rawByTerm
    }

    private fun isBetterOverallAttempt(candidate: ResolvedGradeRow, current: ResolvedGradeRow): Boolean {
        if (candidate.countableForGpa != current.countableForGpa) return candidate.countableForGpa
        if (candidate.isFailed != current.isFailed) return !candidate.isFailed

        val candGp = candidate.gradePoint ?: -1.0
        val currGp = current.gradePoint ?: -1.0
        if (candGp > currGp + 1e-9) return true
        if (candGp + 1e-9 < currGp) return false

        // 若两次均挂科且绩点相同（通常均为 0），保留首次考试记录即可，不无谓切换
        if (candidate.isFailed && current.isFailed) return false

        val candScore = candidate.numericScore ?: -1.0
        val currScore = current.numericScore ?: -1.0
        return candScore > currScore + 1e-9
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
        val termEligibleRows = rows.filter { !it.isDuplicateInTerm }
        val deduplicatedCount = rows.count { it.isDuplicateInTerm }
        val passedLaterCount = termEligibleRows.count { it.passedByLaterAttempt }
        val agg = summarizeRows(termEligibleRows)
        return TermGpaSummary(
            term = term,
            termLabel = termLabel(term),
            gpa = agg.gpa,
            weightedAverageScore = agg.weightedAvg,
            totalCredits = agg.totalCredits,
            passedCredits = agg.passedCredits,
            totalCreditGradePoints = agg.totalCgp,
            courseCount = termEligibleRows.size,
            countedCourseCount = agg.countedCount,
            skippedCourseCount = termEligibleRows.size - agg.countedCount,
            failedCourseCount = agg.failedCount,
            deduplicatedRecordCount = deduplicatedCount,
            passedLaterCourseCount = passedLaterCount,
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
    val deduplicatedRecordCount: Int = 0,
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
    val deduplicatedRecordCount: Int = 0,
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
                "课程总数,${summary.courseCount},计入GPA门数,${summary.countedCourseCount}," +
                "不及格门数,${summary.failedCourseCount},去重条数,${summary.deduplicatedRecordCount}",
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
        sb.appendLine("学期,课程名称,课程代码,成绩,学分,绩点,学分绩点,课程性质,成绩性质,考核方式,备注,作废,统计说明")
        summary.terms.forEach { term ->
            term.rows.forEach { row ->
                val g = row.grade
                val statusNote = when {
                    row.isVoided -> "已作废"
                    else -> row.statusBadgeLabel().orEmpty()
                }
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
                        statusNote,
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
        val extraSummary = buildList {
            if (summary.failedCourseCount > 0) add("不及格 ${summary.failedCourseCount} 门")
            if (summary.passedLaterCourseCount > 0) add("其中 ${summary.passedLaterCourseCount} 门后续已通过")
            if (summary.deduplicatedRecordCount > 0) add("已去重 ${summary.deduplicatedRecordCount} 条补考/重修")
        }.joinToString("，")
        sb.appendLine(
            "已计学分：${WhpuGradeGpaCalculator.formatCredits(summary.totalCredits)}" +
                "（通过 ${WhpuGradeGpaCalculator.formatCredits(summary.passedCredits)}）" +
                "  |  共 ${summary.courseCount} 门（计入 ${summary.countedCourseCount} 门" +
                (if (extraSummary.isNotEmpty()) "，$extraSummary" else "") + "）",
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
                    val statusMark = when {
                        row.isVoided -> "（已作废）"
                        else -> row.statusBadgeLabel()?.let { "（$it）" }.orEmpty()
                    }
                    sb.appendLine(
                        "  ${idx + 1}. ${g.courseName}$nature$statusMark  " +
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
            deduplicatedRecordCount = summary.deduplicatedRecordCount,
            terms = summary.terms.map { t ->
                GradeExportTermPayload(
                    termLabel = t.termLabel,
                    year = t.term.year,
                    code = t.term.code,
                    gpa = t.gpa,
                    weightedAverageScore = t.weightedAverageScore,
                    totalCredits = t.totalCredits,
                    courseCount = t.courseCount,
                    deduplicatedRecordCount = t.deduplicatedRecordCount,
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
