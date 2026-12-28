package com.zzupocket.app.data.whpu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WhpuGradeAnalyticsTest {

    private fun grade(
        name: String,
        score: String? = "85",
        credits: String? = "3.0",
        gp: String? = "3.5",
        cgp: String? = "10.5",
        nature: String? = "专业必修课",
        voided: String? = "否",
        examType: String? = "正常考试",
        code: String? = "CODE_$name",
    ) = WhpuGrade(
        courseName = name,
        courseCode = code,
        grade = score,
        credits = credits,
        courseNature = nature,
        examType = examType,
        remark = null,
        voided = voided,
        assessment = "考试",
        gradePoint = gp,
        creditGradePoint = cgp,
    )

    @Test
    fun `calculates weighted GPA and average score across multiple terms`() {
        val term1 = WhpuGradesSnapshot(
            term = WhpuTerm(2025, "3"),
            grades = listOf(
                grade("高等数学", score = "90", credits = "4.0", gp = "4.0", cgp = "16.0"),
                grade("大学英语", score = "80", credits = "2.0", gp = "3.0", cgp = "6.0"),
            ),
            fetchedAt = 1000L,
        )
        val term2 = WhpuGradesSnapshot(
            term = WhpuTerm(2025, "12"),
            grades = listOf(
                grade("数据结构", score = "95", credits = "4.0", gp = "4.5", cgp = "18.0"),
            ),
            fetchedAt = 2000L,
        )

        val summary = WhpuGradeGpaCalculator.calculate(listOf(term2, term1))
        // Total CGP = 16 + 6 + 18 = 40.0, Total Credits = 10.0 -> GPA = 4.00
        assertEquals(4.0, summary.gpa!!, 1e-6)
        // Weighted score = (90*4 + 80*2 + 95*4) / 10 = (360 + 160 + 380) / 10 = 90.0
        assertEquals(90.0, summary.weightedAverageScore!!, 1e-6)
        assertEquals(10.0, summary.totalCredits, 1e-6)
        assertEquals(10.0, summary.passedCredits, 1e-6)
        assertEquals(3, summary.countedCourseCount)
        assertEquals(0, summary.failedCourseCount)
        // Terms sorted chronologically (term1 before term2)
        assertEquals("3", summary.terms[0].term.code)
        assertEquals("12", summary.terms[1].term.code)
        assertEquals(22.0 / 6.0, summary.terms[0].gpa!!, 1e-6)
        assertEquals(4.5, summary.terms[1].gpa!!, 1e-6)
    }

    @Test
    fun `skips voided and zero credit courses and falls back when official gp missing`() {
        val snap = WhpuGradesSnapshot(
            term = WhpuTerm(2026, "3"),
            grades = listOf(
                grade("课程A", score = "85", credits = "2.0", gp = null, cgp = null), // fallback gp = 3.5, cgp = 7.0
                grade("课程B", score = "优秀", credits = "2.0", gp = null, cgp = null), // fallback gp = 4.5, cgp = 9.0
                grade("挂科课", score = "52", credits = "2.0", gp = "0", cgp = "0"),   // failed: counts in totalCredits, not passedCredits
                grade("作废课", score = "40", credits = "3.0", gp = "0", cgp = "0", voided = "是"),
                grade("零学分", score = "合格", credits = "0", gp = null, cgp = null),
            ),
            fetchedAt = 1000L,
        )

        val summary = WhpuGradeGpaCalculator.calculate(listOf(snap))
        assertEquals(5, summary.courseCount)
        assertEquals(3, summary.countedCourseCount)
        assertEquals(2, summary.skippedCourseCount)
        assertEquals(1, summary.failedCourseCount)
        assertEquals(6.0, summary.totalCredits, 1e-6)
        assertEquals(4.0, summary.passedCredits, 1e-6)
        assertEquals(16.0 / 6.0, summary.gpa!!, 1e-6)
    }

    @Test
    fun `filters required only and excludes general electives`() {
        val snap = WhpuGradesSnapshot(
            term = WhpuTerm(2026, "3"),
            grades = listOf(
                grade("高数", credits = "4.0", gp = "4.0", cgp = "16.0", nature = "公共必修课"),
                grade("专业选修", credits = "2.0", gp = "3.0", cgp = "6.0", nature = "专业选修课"),
                grade("声乐基础", credits = "1.5", gp = "4.5", cgp = "6.75", nature = "通识教育选修课"),
            ),
            fetchedAt = 1000L,
        )

        val required = WhpuGradeGpaCalculator.calculate(listOf(snap), GradeFilter.REQUIRED_ONLY)
        assertEquals(1, required.courseCount)
        assertEquals(4.0, required.gpa!!, 1e-6)

        val noGen = WhpuGradeGpaCalculator.calculate(listOf(snap), GradeFilter.EXCLUDE_GENERAL_ELECTIVE)
        assertEquals(2, noGen.courseCount)
        assertEquals(22.0 / 6.0, noGen.gpa!!, 1e-6)
    }

    @Test
    fun `exports UTF-8 BOM CSV plain text and JSON cleanly`() {
        val snap = WhpuGradesSnapshot(
            term = WhpuTerm(2026, "3"),
            grades = listOf(
                grade("计算机网络,进阶", score = "92", credits = "3.0", gp = "4.2", cgp = "12.6"),
            ),
            fetchedAt = 1000L,
        )
        val summary = WhpuGradeGpaCalculator.calculate(listOf(snap))
        val now = Instant.parse("2026-12-17T08:00:00Z")

        val csv = WhpuGradeExporter.toCsv(summary, "2026-2027 第一学期", GradeFilter.ALL, now)
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"计算机网络,进阶\""))
        assertTrue(csv.contains("4.2000"))

        val txt = WhpuGradeExporter.toPlainText(summary, "2026-2027 第一学期", GradeFilter.ALL, now)
        assertTrue(txt.contains("平均学分绩点（GPA）：4.2000"))
        assertTrue(txt.contains("计算机网络,进阶"))

        val json = WhpuGradeExporter.toJson(summary, "2026-2027 第一学期", GradeFilter.ALL, now)
        assertNotNull(json)
        assertTrue(json.contains("\"gpa\": 4.2"))
        assertTrue(json.contains("计算机网络,进阶"))
    }

    @Test
    fun `deduplicates fail makeup and cross-term retake under 2B per-term rule`() {
        val term1 = WhpuGradesSnapshot(
            term = WhpuTerm(2024, "3"),
            grades = listOf(
                grade("高等数学", score = "90", credits = "4.0", gp = "4.0", cgp = "16.0", code = "MATH01"),
                grade("有机化学", score = "45", credits = "3.0", gp = "0", cgp = "0", examType = "正常考试", code = "CHEM01"),
                grade("有机化学", score = "50", credits = "3.0", gp = "0", cgp = "0", examType = "补考一", code = "CHEM01"),
            ),
            fetchedAt = 1000L,
        )
        val term2 = WhpuGradesSnapshot(
            term = WhpuTerm(2025, "3"),
            grades = listOf(
                grade("有机化学", score = "75", credits = "3.0", gp = "2.5", cgp = "7.5", examType = "重修", code = "CHEM01"),
                grade("物理化学", score = "80", credits = "2.0", gp = "3.0", cgp = "6.0", code = "PCHEM01"),
            ),
            fetchedAt = 2000L,
        )

        val overall = WhpuGradeGpaCalculator.calculate(listOf(term1, term2))
        // Overall counts each unique course once using best attempt:
        // MATH01 (4cr, 16cgp, 90) + CHEM01 retake (3cr, 7.5cgp, 75) + PCHEM01 (2cr, 6cgp, 80)
        // Total credits = 9.0, Total CGP = 29.5 -> GPA = 29.5 / 9.0
        assertEquals(9.0, overall.totalCredits, 1e-6)
        assertEquals(9.0, overall.passedCredits, 1e-6)
        assertEquals(29.5 / 9.0, overall.gpa!!, 1e-6)
        assertEquals((90.0 * 4.0 + 75.0 * 3.0 + 80.0 * 2.0) / 9.0, overall.weightedAverageScore!!, 1e-6)
        assertEquals(3, overall.courseCount)
        assertEquals(3, overall.countedCourseCount)
        assertEquals(0, overall.failedCourseCount)
        assertEquals(2, overall.deduplicatedRecordCount)

        // Term 1 (2B): MATH01 (4cr, 16) + CHEM01 first exam (3cr, 0) = 7cr, 16/7 GPA; makeup not double-counted
        val t1 = overall.terms[0]
        assertEquals(7.0, t1.totalCredits, 1e-6)
        assertEquals(4.0, t1.passedCredits, 1e-6)
        assertEquals(16.0 / 7.0, t1.gpa!!, 1e-6)
        assertEquals(2, t1.countedCourseCount)
        assertEquals(1, t1.failedCourseCount)
        assertEquals(1, t1.passedLaterCourseCount)
        assertEquals(1, t1.deduplicatedRecordCount)
        assertEquals(3, t1.rows.size) // all exam records preserved
        val chemInitial = t1.rows[1]
        assertEquals(GradeRowDedupRole.FIRST_ATTEMPT_SUPERSEDED, chemInitial.dedupRole)
        assertTrue(chemInitial.passedByLaterAttempt)
        assertEquals("已通过（重修）", chemInitial.statusBadgeLabel())
        val chemMakeup = t1.rows[2]
        assertEquals(GradeRowDedupRole.SAME_TERM_REPEAT_EXCLUDED, chemMakeup.dedupRole)
        assertEquals("不重复计入", chemMakeup.statusBadgeLabel())

        // Term 2 (2B): CHEM01 retake preserved in rows but not counted in term 2; only PCHEM01 counted
        val t2 = overall.terms[1]
        assertEquals(2.0, t2.totalCredits, 1e-6)
        assertEquals(3.0, t2.gpa!!, 1e-6)
        assertEquals(1, t2.countedCourseCount)
        assertEquals(0, t2.failedCourseCount)
        assertEquals(1, t2.deduplicatedRecordCount)
        assertEquals(2, t2.rows.size)
        val chemRetake = t2.rows[0]
        assertEquals(GradeRowDedupRole.LATER_TERM_REPEAT_OVERALL_BEST, chemRetake.dedupRole)
        assertEquals("总汇采纳 · 本学期不重复计", chemRetake.statusBadgeLabel())

        // Single-term query matches per-term breakdown consistently
        val singleT1 = WhpuGradeGpaCalculator.calculateForTerm(term1, listOf(term1, term2))
        assertEquals(t1.gpa!!, singleT1.gpa!!, 1e-6)
        assertEquals(7.0, singleT1.totalCredits, 1e-6)
        assertEquals(1, singleT1.passedLaterCourseCount)

        val singleT2 = WhpuGradeGpaCalculator.calculateForTerm(term2, listOf(term1, term2))
        assertEquals(3.0, singleT2.gpa!!, 1e-6)
        assertEquals(2.0, singleT2.totalCredits, 1e-6)
        assertEquals(1, singleT2.deduplicatedRecordCount)

        // Exports include deduplication annotations cleanly
        val now = Instant.parse("2026-12-20T03:00:00Z")
        val csv = WhpuGradeExporter.toCsv(overall, "全部已缓存学期", GradeFilter.ALL, now)
        assertTrue(csv.contains("去重条数,2"))
        assertTrue(csv.contains("已通过（重修）"))
        assertTrue(csv.contains("总汇采纳 · 本学期不重复计"))
        val txt = WhpuGradeExporter.toPlainText(overall, "全部已缓存学期", GradeFilter.ALL, now)
        assertTrue(txt.contains("已去重 2 条补考/重修"))
    }

    @Test
    fun `same-term makeup pass identifies normal exam first regardless of server row order`() {
        val term = WhpuGradesSnapshot(
            term = WhpuTerm(2024, "12"),
            // Server returned 补考一 before 正常考试
            grades = listOf(
                grade("线性代数", score = "60", credits = "3.0", gp = "1.0", cgp = "3.0", examType = "补考一", code = "LA01"),
                grade("线性代数", score = "48", credits = "3.0", gp = "0", cgp = "0", examType = "正常考试", code = "LA01"),
            ),
            fetchedAt = 1000L,
        )

        val overall = WhpuGradeGpaCalculator.calculate(listOf(term))
        assertEquals(3.0, overall.totalCredits, 1e-6)
        assertEquals(1.0, overall.gpa!!, 1e-6)
        assertEquals(0, overall.failedCourseCount)
        assertEquals(1, overall.deduplicatedRecordCount)

        val termSummary = overall.terms.single()
        assertEquals(3.0, termSummary.totalCredits, 1e-6)
        assertEquals(0.0, termSummary.gpa!!, 1e-6)
        assertEquals(1, termSummary.passedLaterCourseCount)
        assertEquals(GradeRowDedupRole.SAME_TERM_REPEAT_OVERALL_BEST, termSummary.rows[0].dedupRole)
        assertEquals("总汇采纳 · 分学期不重复计", termSummary.rows[0].statusBadgeLabel())
        assertEquals(GradeRowDedupRole.FIRST_ATTEMPT_SUPERSEDED, termSummary.rows[1].dedupRole)
        assertTrue(termSummary.rows[1].passedByLaterAttempt)
        assertEquals("已通过（补考）", termSummary.rows[1].statusBadgeLabel())
    }

    @Test
    fun `unpassed makeup is not double-counted in credits or failed count`() {
        val term = WhpuGradesSnapshot(
            term = WhpuTerm(2025, "3"),
            grades = listOf(
                grade("有机化学", score = "42", credits = "3.0", gp = "0", cgp = "0", examType = "正常考试", code = "CHEM01"),
                grade("有机化学", score = "51", credits = "3.0", gp = "0", cgp = "0", examType = "补考一", code = "CHEM01"),
            ),
            fetchedAt = 1000L,
        )

        val overall = WhpuGradeGpaCalculator.calculate(listOf(term))
        assertEquals(3.0, overall.totalCredits, 1e-6)
        assertEquals(0.0, overall.passedCredits, 1e-6)
        assertEquals(0.0, overall.gpa!!, 1e-6)
        assertEquals(1, overall.countedCourseCount)
        assertEquals(1, overall.failedCourseCount)
        assertEquals(1, overall.deduplicatedRecordCount)
        assertFalse(overall.terms.single().rows[0].passedByLaterAttempt)
    }

    @Test
    fun `skips empty terms in overall summary and ignores unpublished grades with placeholder zero gp`() {
        val finishedTerm = WhpuGradesSnapshot(
            term = WhpuTerm(2025, "12"),
            grades = listOf(
                grade("大学物理", score = "85", credits = "3.0", gp = "3.5", cgp = "10.5", code = "PHY01"),
                grade("未出分课", score = null, credits = "2.0", gp = "0", cgp = "0", code = "TBD01"),
                grade("空白成绩", score = "  ", credits = "2.0", gp = "0", cgp = "0", code = "TBD02"),
            ),
            fetchedAt = 1000L,
        )
        val ongoingEmptyTerm = WhpuGradesSnapshot(
            term = WhpuTerm(2026, "3"),
            grades = emptyList(),
            fetchedAt = 2000L,
        )

        val overall = WhpuGradeGpaCalculator.calculate(listOf(finishedTerm, ongoingEmptyTerm))
        // Empty term skipped completely; unpublished placeholder rows skipped & not failed
        assertEquals(1, overall.terms.size)
        assertEquals(WhpuTerm(2025, "12"), overall.terms.single().term)
        assertEquals(3.5, overall.gpa!!, 1e-6)
        assertEquals(85.0, overall.weightedAverageScore!!, 1e-6)
        assertEquals(3.0, overall.totalCredits, 1e-6)
        assertEquals(1, overall.countedCourseCount)
        assertEquals(2, overall.skippedCourseCount)
        assertEquals(0, overall.failedCourseCount)

        // Single-term view of the unfinished empty semester stays displayable with null GPA and 0 credits
        val emptyView = WhpuGradeGpaCalculator.calculateForTerm(ongoingEmptyTerm, listOf(finishedTerm, ongoingEmptyTerm))
        assertNull(emptyView.gpa)
        assertNull(emptyView.weightedAverageScore)
        assertEquals(0.0, emptyView.totalCredits, 1e-6)
        assertEquals(1, emptyView.terms.size)
        assertTrue(emptyView.terms.single().rows.isEmpty())
    }

    @Test
    fun `infers 5_0 max gpa from official WHPU numeric grades and high grade points`() {
        val snap = WhpuGradesSnapshot(
            term = WhpuTerm(2025, "3"),
            grades = listOf(
                grade("高等数学", score = "92", credits = "4.0", gp = "4.2", cgp = "16.8"),
                grade("大学英语", score = "84", credits = "2.0", gp = "3.4", cgp = "6.8"),
            ),
            fetchedAt = 1000L,
        )
        assertEquals(5.0, WhpuGradeGpaCalculator.inferMaxGpa(listOf(snap))!!, 1e-6)

        val resolved = WhpuGradeGpaCalculator.resolveMaxGpa(listOf(snap), overrideMaxGpa = null)
        assertEquals(5.0, resolved.maxGpa, 1e-6)
        assertFalse(resolved.isCustom)
        assertTrue(resolved.inferredFromGrades)
    }

    @Test
    fun `infers 4_0 max gpa when high scores cap at 4_0 and falls back to 5_0 when empty`() {
        val fourScaleSnap = WhpuGradesSnapshot(
            term = WhpuTerm(2025, "3"),
            grades = listOf(
                grade("微积分", score = "95", credits = "4.0", gp = "4.0", cgp = "16.0"),
                grade("线性代数", score = "93", credits = "3.0", gp = "4.0", cgp = "12.0"),
                grade("物理", score = "87", credits = "3.0", gp = "3.7", cgp = "11.1"),
            ),
            fetchedAt = 1000L,
        )
        assertEquals(4.0, WhpuGradeGpaCalculator.inferMaxGpa(listOf(fourScaleSnap))!!, 1e-6)

        // 空成绩兜底默认 5.0
        val emptyResolved = WhpuGradeGpaCalculator.resolveMaxGpa(emptyList(), overrideMaxGpa = null)
        assertEquals(5.0, emptyResolved.maxGpa, 1e-6)
        assertFalse(emptyResolved.isCustom)
        assertFalse(emptyResolved.inferredFromGrades)

        // 手动纠错优先于自动推断
        val customResolved = WhpuGradeGpaCalculator.resolveMaxGpa(listOf(fourScaleSnap), overrideMaxGpa = 4.5)
        assertEquals(4.5, customResolved.maxGpa, 1e-6)
        assertTrue(customResolved.isCustom)
        assertFalse(customResolved.inferredFromGrades)
    }
}
