package com.zzupocket.app.data.whpu

import com.zzupocket.app.domain.Period
import com.zzupocket.app.domain.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseRescheduleTest {

    private val periods = listOf(
        Period(1, "第1节", 820, 905, "MORNING", 1),
        Period(2, "第2节", 910, 955, "MORNING", 1),
        Period(3, "第3节", 1015, 1100, "MORNING", 2),
        Period(4, "第4节", 1105, 1150, "MORNING", 2),
        Period(5, "第5节", 1400, 1445, "AFTERNOON", 3),
        Period(6, "第6节", 1450, 1535, "AFTERNOON", 3),
    )

    private fun session(
        id: String,
        code: String = "MATH101",
        name: String = "高等数学",
        source: String = "whpu",
        week: Int = 5,
        weekday: Int = 3,
        startUnit: Int = 1,
        endUnit: Int = 2,
        room: String? = "教1-201",
        date: String? = "2026-10-07",
    ) = Session(
        id = id,
        semesterId = 20261,
        source = source,
        courseCode = code,
        courseName = name,
        weekIndex = week,
        weekday = weekday,
        startUnit = startUnit,
        endUnit = endUnit,
        date = date,
        startTime = "08:20",
        endTime = "09:55",
        teacherName = "张老师",
        roomText = room,
        campusText = "金银湖",
        color = null,
    )

    @Test
    fun `single session move updates slot time room and clears old date`() {
        val raw = listOf(session("whpu:20261:0:5"))
        val rule = CourseReschedule(
            id = "r1",
            targetSessionId = "whpu:20261:0:5",
            courseCode = "MATH101",
            courseName = "高等数学",
            origWeekIndex = 5,
            origWeekday = 3,
            origStartUnit = 1,
            origEndUnit = 2,
            origRoom = "教1-201",
            cancelled = false,
            newWeekIndex = 6,
            newWeekday = 6,
            newStartUnit = 3,
            newEndUnit = 4,
            newRoom = "教2-305",
            note = "老师调课",
        )

        val out = CourseRescheduleEngine.apply(raw, listOf(rule), periods)
        assertEquals(1, out.size)
        val moved = out.single()
        assertEquals(6, moved.weekIndex)
        assertEquals(6, moved.weekday)
        assertEquals(3, moved.startUnit)
        assertEquals(4, moved.endUnit)
        assertEquals("教2-305", moved.roomText)
        assertEquals("10:15", moved.startTime)
        assertEquals("11:50", moved.endTime)
        assertNull(moved.date)
    }

    @Test
    fun `single session cancel hides target session only`() {
        val raw = listOf(
            session("s1", name = "高等数学", startUnit = 1, endUnit = 2),
            session("s2", code = "ENG101", name = "大学英语", startUnit = 3, endUnit = 4),
        )
        val rule = CourseReschedule(
            id = "r1",
            targetSessionId = "s1",
            courseCode = "MATH101",
            courseName = "高等数学",
            origWeekIndex = 5,
            origWeekday = 3,
            origStartUnit = 1,
            origEndUnit = 2,
            cancelled = true,
        )

        val out = CourseRescheduleEngine.apply(raw, listOf(rule), periods)
        assertEquals(listOf("s2"), out.map { it.id })
    }

    @Test
    fun `re-rescheduling preserves original coordinates and reverting to original drops rule`() {
        val first = CourseReschedule(
            id = "r1",
            targetSessionId = "s1",
            courseCode = "MATH101",
            courseName = "高等数学",
            origWeekIndex = 5,
            origWeekday = 3,
            origStartUnit = 1,
            origEndUnit = 2,
            origRoom = "教1-201",
            newWeekIndex = 5,
            newWeekday = 6,
            newStartUnit = 3,
            newEndUnit = 4,
        )
        val list1 = CourseRescheduleEngine.upsertSingle(emptyList(), first)
        assertEquals(1, list1.size)

        // Move again from (5,6,3-4) to (6,2,5-6): orig* must remain (5,3,1-2)
        val second = CourseReschedule(
            id = "r2",
            targetSessionId = "s1",
            courseCode = "MATH101",
            courseName = "高等数学",
            origWeekIndex = 5,
            origWeekday = 6,
            origStartUnit = 3,
            origEndUnit = 4,
            origRoom = "教1-201",
            newWeekIndex = 6,
            newWeekday = 2,
            newStartUnit = 5,
            newEndUnit = 6,
        )
        val list2 = CourseRescheduleEngine.upsertSingle(list1, second)
        assertEquals(1, list2.size)
        assertEquals("r1", list2.single().id)
        assertEquals(5, list2.single().origWeekIndex)
        assertEquals(3, list2.single().origWeekday)
        assertEquals(1, list2.single().origStartUnit)
        assertEquals(6, list2.single().newWeekIndex)
        assertEquals(2, list2.single().newWeekday)

        // Move back to original slot with unchanged room -> rule auto-removed
        val backToOrig = second.copy(
            newWeekIndex = 5,
            newWeekday = 3,
            newStartUnit = 1,
            newEndUnit = 2,
            newRoom = "教1-201",
        )
        val list3 = CourseRescheduleEngine.upsertSingle(list2, backToOrig)
        assertTrue(list3.isEmpty())
    }

    @Test
    fun `fallback matching survives timetable re-import id reordering`() {
        val reimported = listOf(
            session("whpu:20261:9:5", code = "MATH101", week = 5, weekday = 3, startUnit = 1, endUnit = 2),
        )
        val ruleWithOldId = CourseReschedule(
            id = "r1",
            targetSessionId = "whpu:20261:0:5",
            courseCode = "MATH101",
            courseName = "高等数学",
            origWeekIndex = 5,
            origWeekday = 3,
            origStartUnit = 1,
            origEndUnit = 2,
            newWeekIndex = 5,
            newWeekday = 6,
            newStartUnit = 1,
            newEndUnit = 2,
        )

        val out = CourseRescheduleEngine.apply(reimported, listOf(ruleWithOldId), periods)
        assertEquals(6, out.single().weekday)
    }

    @Test
    fun `whole day move shifts only school sessions and batch revert restores all`() {
        val raw = listOf(
            session("s1", code = "MATH", name = "高等数学", week = 5, weekday = 3, startUnit = 1, endUnit = 2),
            session("s2", code = "ENG", name = "大学英语", week = 5, weekday = 3, startUnit = 3, endUnit = 4),
            session("c1", code = "P1", name = "社团例会", source = "custom", week = 5, weekday = 3, startUnit = 5, endUnit = 6),
            session("s3", code = "PE", name = "体育", week = 5, weekday = 4, startUnit = 1, endUnit = 2),
        )

        val (rules, affected) = CourseRescheduleEngine.buildWholeDayAdjustment(
            rawSessions = raw,
            existing = emptyList(),
            fromWeek = 5,
            fromWeekday = 3,
            toWeek = 5,
            toWeekday = 6,
            mode = WholeDayRescheduleMode.MOVE,
            note = "国庆调休",
            now = 1000L,
        )
        assertEquals(2, affected)
        assertEquals(2, rules.size)
        assertEquals(setOf("day_1000"), rules.map { it.batchId }.toSet())

        val applied = CourseRescheduleEngine.apply(raw, rules, periods)
        // s1 and s2 moved to Saturday; custom c1 stays on Wednesday; s3 stays on Thursday
        assertEquals(6, applied.first { it.id == "s1" }.weekday)
        assertEquals(6, applied.first { it.id == "s2" }.weekday)
        assertEquals(3, applied.first { it.id == "c1" }.weekday)
        assertEquals(4, applied.first { it.id == "s3" }.weekday)

        val revertedRules = CourseRescheduleEngine.removeByBatch(rules, "day_1000")
        assertTrue(revertedRules.isEmpty())
    }

    @Test
    fun `whole day cancel hides school courses while keeping custom plans`() {
        val raw = listOf(
            session("s1", week = 5, weekday = 1, startUnit = 1, endUnit = 2),
            session("c1", source = "custom", week = 5, weekday = 1, startUnit = 5, endUnit = 6),
        )

        val (rules, affected) = CourseRescheduleEngine.buildWholeDayAdjustment(
            rawSessions = raw,
            existing = emptyList(),
            fromWeek = 5,
            fromWeekday = 1,
            toWeek = 5,
            toWeekday = 1,
            mode = WholeDayRescheduleMode.CANCEL,
            note = "放假",
            now = 2000L,
        )
        assertEquals(1, affected)
        val applied = CourseRescheduleEngine.apply(raw, rules, periods)
        assertEquals(listOf("c1"), applied.map { it.id })
    }

    @Test
    fun `same day whole day move is no-op`() {
        val raw = listOf(session("s1", week = 5, weekday = 3))
        val (rules, affected) = CourseRescheduleEngine.buildWholeDayAdjustment(
            rawSessions = raw,
            existing = emptyList(),
            fromWeek = 5,
            fromWeekday = 3,
            toWeek = 5,
            toWeekday = 3,
            mode = WholeDayRescheduleMode.MOVE,
        )
        assertEquals(0, affected)
        assertTrue(rules.isEmpty())
    }

    @Test
    fun `findConflicts detects overlap and excludes self`() {
        val active = listOf(
            session("s1", name = "高等数学", week = 5, weekday = 3, startUnit = 1, endUnit = 2),
            session("s2", name = "大学英语", week = 5, weekday = 3, startUnit = 2, endUnit = 3),
            session("s3", name = "体育", week = 5, weekday = 3, startUnit = 5, endUnit = 6),
        )
        val conflicts = CourseRescheduleEngine.findConflicts(
            activeSessions = active,
            excludeSessionId = "s1",
            weekIndex = 5,
            weekday = 3,
            startUnit = 1,
            endUnit = 2,
        )
        assertEquals(listOf("s2"), conflicts.map { it.id })
    }

    @Test
    fun `json round trip and malformed json fallback`() {
        val items = listOf(
            CourseReschedule(
                id = "r1",
                targetSessionId = "s1",
                courseCode = "MATH",
                courseName = "高数",
                origWeekIndex = 2,
                origWeekday = 1,
                origStartUnit = 1,
                origEndUnit = 2,
                newWeekIndex = 2,
                newWeekday = 6,
                newStartUnit = 3,
                newEndUnit = 4,
                note = "补课",
            ),
        )
        val encoded = CourseRescheduleEngine.encode(items)
        assertEquals(items, CourseRescheduleEngine.decode(encoded))
        assertTrue(CourseRescheduleEngine.decode("not-json").isEmpty())
        assertTrue(CourseRescheduleEngine.decode(null).isEmpty())
    }
}
