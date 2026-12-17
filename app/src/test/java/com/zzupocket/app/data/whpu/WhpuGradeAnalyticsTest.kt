package com.zzupocket.app.data.whpu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    ) = WhpuGrade(
        courseName = name,
        courseCode = "C001",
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
}
