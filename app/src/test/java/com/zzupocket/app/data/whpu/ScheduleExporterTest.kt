package com.zzupocket.app.data.whpu

import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.data.repo.ScheduleRepository
import com.zzupocket.app.domain.Session
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ScheduleExporterTest {
    private val term = WhpuTerm(2026, "3")
    private val settings = WeekSettings(LocalDate.of(2026, 9, 7), confirmed = true)
    private val exportedAt = Instant.parse("2026-09-01T00:00:00Z")

    private fun bundle(): ScheduleExportBundle = ScheduleExportBundle(
        semesterName = "2026-2027 第一学期",
        semesterId = term.semesterId,
        weekSettings = settings,
        periods = WhpuCalendar.periods(),
        sessions = listOf(
            Session(
                id = "c1", semesterId = term.semesterId, source = "whpu", courseCode = "CS101",
                courseName = "数据结构,算法;基础", weekIndex = 1, weekday = 1, startUnit = 1, endUnit = 2,
                date = null, startTime = null, endTime = null, teacherName = "张老师",
                roomText = "教201", campusText = "金银湖", color = null,
            ),
            Session(
                id = "p1", semesterId = term.semesterId, source = ScheduleRepository.SOURCE_CUSTOM, courseCode = "PLAN-1",
                courseName = "社团例会", weekIndex = 1, weekday = 3, startUnit = 9, endUnit = 10,
                date = null, startTime = null, endTime = null, teacherName = null,
                roomText = "学生活动中心", campusText = null, color = null,
            ),
        ),
        exams = listOf(
            WhpuExam(
                courseName = "高等数学", courseCode = "MATH-01", timeText = "2027-01-10(09:00-11:00)",
                location = "崇德楼 302", campus = "金银湖", examName = "手动添加",
                remark = "闭卷", retake = null, assessment = null, mode = null, manualId = "m-1",
            ),
            WhpuExam(
                courseName = "待定考试", courseCode = null, timeText = "待定",
                location = null, campus = null, examName = null,
                remark = null, retake = null, assessment = null, mode = null,
            ),
        ),
        exportedAt = exportedAt,
    )

    @Test fun icsExportsCoursesCustomAndTimedExamsAndEscapesSpecialChars() {
        val result = ScheduleExporter.toIcs(bundle(), ScheduleExportOptions())
        assertEquals(3, result.eventCount)
        assertEquals(1, result.skippedCount)
        assertTrue(result.content.contains("BEGIN:VCALENDAR\r\n"))
        assertTrue(result.content.contains("TZID:Asia/Shanghai\r\n"))
        assertTrue(result.content.contains("DTSTART;TZID=Asia/Shanghai:20260907T080000\r\n"))
        assertTrue(result.content.contains("DTEND;TZID=Asia/Shanghai:20260907T094000\r\n"))
        assertTrue(result.content.contains("SUMMARY:数据结构\\,算法\\;基础\r\n"))
        assertTrue(result.content.contains("LOCATION:金银湖 教201\r\n"))
        assertTrue(result.content.contains("SUMMARY:[日程] 社团例会\r\n"))
        assertTrue(result.content.contains("SUMMARY:[考试] 高等数学\r\n"))
        assertTrue(result.content.contains("DTSTART;TZID=Asia/Shanghai:20270110T090000\r\n"))
        assertTrue(result.content.contains("来源：手动添加"))
    }

    @Test fun optionsFilterCoursesCustomAndExamsIndependently() {
        val examsOnly = ScheduleExporter.toIcs(
            bundle(),
            ScheduleExportOptions(includeCourses = false, includeCustom = false, includeExams = true),
        )
        assertEquals(1, examsOnly.eventCount)
        assertTrue(examsOnly.content.contains("[考试] 高等数学"))
        assertFalse(examsOnly.content.contains("社团例会"))
        assertFalse(examsOnly.content.contains("数据结构"))

        val jsonText = ScheduleExporter.toJson(
            bundle(),
            ScheduleExportOptions(includeCourses = true, includeCustom = false, includeExams = false),
        )
        val decoded = Json.decodeFromString<ExportedScheduleJson>(jsonText)
        assertEquals("whpu-pocket-export-v1", decoded.schema)
        assertEquals(1, decoded.sessions.size)
        assertEquals("CS101", decoded.sessions.single().courseCode)
        assertTrue(decoded.exams.isEmpty())
    }

    @Test fun suggestedFileNameSanitizesInvalidCharacters() {
        assertEquals(
            "2026_2027_第一学期.ics",
            ScheduleExporter.suggestedFileName("2026/2027 第一学期", ScheduleExportFormat.ICS),
        )
        assertEquals(
            "2026_2027_第一学期_第5周.png",
            ScheduleExporter.suggestedFileName("2026/2027 第一学期", ScheduleExportFormat.PNG, weekIndex = 5),
        )
    }
}
