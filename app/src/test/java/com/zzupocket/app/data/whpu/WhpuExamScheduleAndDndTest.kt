package com.zzupocket.app.data.whpu

import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.core.WeekStartDay
import com.zzupocket.app.dnd.ClassDndPlanner
import com.zzupocket.app.dnd.countdownAt
import com.zzupocket.app.dnd.nextLesson
import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class WhpuExamScheduleAndDndTest {

    private val term = WhpuTerm(2026, "3")
    private val weekOneStart = LocalDate.of(2026, 9, 7) // Monday
    private val settings = WeekSettings(
        weekOneStart = weekOneStart,
        startDay = WeekStartDay.MONDAY,
        totalWeeks = 18,
        confirmed = true,
    )
    private val periods = listOf(
        Period(1, "第1节", 820, 905, "MORNING", 1),
        Period(2, "第2节", 910, 955, "MORNING", 1),
        Period(3, "第3节", 1015, 1100, "MORNING", 2),
        Period(4, "第4节", 1105, 1150, "MORNING", 2),
        Period(5, "第5节", 1400, 1445, "AFTERNOON", 3),
        Period(6, "第6节", 1450, 1535, "AFTERNOON", 3),
        Period(7, "第7节", 1555, 1640, "AFTERNOON", 4),
        Period(8, "第8节", 1645, 1730, "AFTERNOON", 4),
        Period(9, "第9节", 1900, 1945, "EVENING", 5),
        Period(10, "第10节", 1950, 2035, "EVENING", 5),
    )

    private fun manualExam(
        id: String = "m1",
        name: String = "高等数学期末考试",
        date: LocalDate = LocalDate.of(2026, 9, 16), // Week 2 Wednesday
        start: LocalTime = LocalTime.of(9, 0),
        end: LocalTime = LocalTime.of(11, 0),
        location: String? = "教1-201",
        campus: String? = "金银湖",
    ) = WhpuExam(
        courseName = name,
        courseCode = null,
        timeText = WhpuExamAgenda.formatTime(date, start, end),
        location = location,
        campus = campus,
        examName = "手动添加",
        remark = "座号 18",
        retake = null,
        assessment = null,
        mode = null,
        manualId = id,
    )

    @Test
    fun `toTimetableSessions maps manual exam into exact week weekday and overlapping units`() {
        val exam = manualExam(
            date = LocalDate.of(2026, 9, 16), // Week 2 Wednesday
            start = LocalTime.of(9, 0),
            end = LocalTime.of(11, 0),
        )
        val sessions = WhpuExamAgenda.toTimetableSessions(
            semesterId = term.semesterId,
            exams = listOf(exam),
            weekSettings = settings,
            periods = periods,
        )
        assertEquals(1, sessions.size)
        val s = sessions.single()
        assertEquals(WhpuExamAgenda.SOURCE_EXAM, s.source)
        assertEquals(2, s.weekIndex)
        assertEquals(3, s.weekday)
        assertEquals(1, s.startUnit) // 09:00 overlaps period 1 (08:20-09:05)
        assertEquals(3, s.endUnit)   // 11:00 overlaps period 3 (10:15-11:00)
        assertEquals("09:00", s.startTime)
        assertEquals("11:00", s.endTime)
        assertEquals("教1-201", s.roomText)
        assertEquals(exam, WhpuExamAgenda.findExamForSession(listOf(exam), s))
    }

    @Test
    fun `toTimetableSessions handles noon exam outside period intervals`() {
        val noonExam = manualExam(
            id = "m2",
            date = LocalDate.of(2026, 9, 18), // Week 2 Friday
            start = LocalTime.of(12, 0),
            end = LocalTime.of(13, 30),
        )
        val sessions = WhpuExamAgenda.toTimetableSessions(term.semesterId, listOf(noonExam), settings, periods)
        assertEquals(1, sessions.size)
        val s = sessions.single()
        assertEquals(5, s.startUnit)
        assertTrue(s.endUnit in 5..10)
    }

    @Test
    fun `ClassDndPlanner triggers DND and exam countdown before and during manual exam`() {
        val examDate = LocalDate.of(2026, 12, 20)
        val exam = manualExam(
            name = "数据结构期末",
            date = examDate,
            start = LocalTime.of(9, 0),
            end = LocalTime.of(11, 0),
            location = "恒青教3-102",
            campus = "常青",
        )
        val beforeExam = examDate.atTime(8, 45).atZone(WhpuCalendar.zone).toInstant()
        val duringExam = examDate.atTime(9, 30).atZone(WhpuCalendar.zone).toInstant()

        val planBefore = ClassDndPlanner.plan(
            semesterId = term.semesterId,
            settings = WeekSettings(), // even without weekOneStart, dated exams still schedule
            sessions = emptyList(),
            periods = periods,
            now = beforeExam,
            exams = listOf(exam),
        )
        assertFalse(planBefore.active)
        val next = planBefore.nextLesson(beforeExam)
        assertNotNull(next)
        assertTrue(next!!.isExam)
        val preCountdown = next.countdownAt(beforeExam, leadMinutes = 20)
        assertNotNull(preCountdown)
        assertEquals("09:00-11:00 常青 恒青教3-102", preCountdown!!.titleText())
        assertEquals("【考试】数据结构期末 · 15分钟后开考", preCountdown.subtitleText(beforeExam))
        assertEquals("15分开考", preCountdown.shortChipText(beforeExam))

        val planDuring = ClassDndPlanner.plan(
            semesterId = term.semesterId,
            settings = WeekSettings(),
            sessions = emptyList(),
            periods = periods,
            now = duringExam,
            exams = listOf(exam),
        )
        assertTrue(planDuring.active)
        val inExamCountdown = planDuring.nextLesson(duringExam)!!.countdownAt(duringExam, leadMinutes = 20)!!
        assertTrue(inExamCountdown.inClass)
        assertEquals("【考试】数据结构期末 · 90分钟后结束", inExamCountdown.subtitleText(duringExam))
        assertEquals("90分结束", inExamCountdown.shortChipText(duringExam))
    }

    @Test
    fun `ClassDndPlanner prioritizes exam over overlapping regular class`() {
        val examDate = LocalDate.of(2026, 9, 16) // Week 2 Wednesday
        val regularClass = Session(
            id = "whpu:cls1",
            semesterId = term.semesterId,
            source = "whpu",
            courseCode = "C1",
            courseName = "普通课程",
            weekIndex = 2,
            weekday = 3,
            startUnit = 1,
            endUnit = 2,
            date = null,
            startTime = "08:20",
            endTime = "09:55",
            teacherName = "王老师",
            roomText = "教1-101",
            campusText = "金银湖",
            color = null,
        )
        val exam = manualExam(
            name = "英语口语测试",
            date = examDate,
            start = LocalTime.of(8, 20),
            end = LocalTime.of(9, 55),
        )
        val now = examDate.atTime(8, 10).atZone(WhpuCalendar.zone).toInstant()
        val plan = ClassDndPlanner.plan(
            semesterId = term.semesterId,
            settings = settings,
            sessions = listOf(regularClass),
            periods = periods,
            now = now,
            exams = listOf(exam),
        )
        val next = plan.nextLesson(now)!!
        assertTrue(next.isExam)
        assertEquals("英语口语测试", next.courseName)
    }
}
