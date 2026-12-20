package com.zzupocket.app.ui.exams

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class WhpuExamEditorTimeTest {

    @Test
    fun `keeps existing end time when still after new start`() {
        assertEquals(
            LocalTime.of(11, 30),
            adjustExamEndTime(LocalTime.of(9, 15), LocalTime.of(11, 30)),
        )
    }

    @Test
    fun `shifts end time forward by two hours when start catches up or passes end`() {
        assertEquals(
            LocalTime.of(13, 0),
            adjustExamEndTime(LocalTime.of(11, 0), LocalTime.of(11, 0)),
        )
        assertEquals(
            LocalTime.of(16, 23),
            adjustExamEndTime(LocalTime.of(14, 23), LocalTime.of(12, 0)),
        )
    }

    @Test
    fun `clamps auto shifted end time to 23 59 near end of day`() {
        assertEquals(
            LocalTime.of(23, 59),
            adjustExamEndTime(LocalTime.of(22, 45), LocalTime.of(22, 0)),
        )
    }

    @Test
    fun `formats exam duration accurately to one minute precision`() {
        assertEquals("时长：2 小时", formatExamDuration(LocalTime.of(9, 0), LocalTime.of(11, 0)))
        assertEquals("时长：1 小时 37 分钟", formatExamDuration(LocalTime.of(9, 13), LocalTime.of(10, 50)))
        assertEquals("时长：45 分钟", formatExamDuration(LocalTime.of(14, 0), LocalTime.of(14, 45)))
        assertNull(formatExamDuration(LocalTime.of(11, 0), LocalTime.of(11, 0)))
        assertNull(formatExamDuration(LocalTime.of(11, 1), LocalTime.of(11, 0)))
    }
}
