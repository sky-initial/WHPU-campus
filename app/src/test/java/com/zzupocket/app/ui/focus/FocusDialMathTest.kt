package com.zzupocket.app.ui.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusDialMathTest {

    @Test
    fun cardinalPositionsSnapToExpectedMinutes() {
        // 3 点钟方向 (dx > 0, dy = 0) -> 15 分钟
        assertEquals(15, FocusDialMath.offsetToMinutes(dx = 100f, dy = 0f))
        // 6 点钟方向 (dx = 0, dy > 0) -> 30 分钟
        assertEquals(30, FocusDialMath.offsetToMinutes(dx = 0f, dy = 100f))
        // 9 点钟方向 (dx < 0, dy = 0) -> 45 分钟
        assertEquals(45, FocusDialMath.offsetToMinutes(dx = -100f, dy = 0f))
        // 12 点钟方向 (dx = 0, dy < 0) -> 60 分钟满圈
        assertEquals(60, FocusDialMath.offsetToMinutes(dx = 0f, dy = -100f))
    }

    @Test
    fun nearTopRightSnapsToFiveMinutesAndSweepClampsSafely() {
        assertEquals(5, FocusDialMath.offsetToMinutes(dx = 45f, dy = -90f))
        assertTrue(FocusDialMath.minutesToSweepRatio(25) in 0.4f..0.45f)
        assertEquals(1f, FocusDialMath.minutesToSweepRatio(90), 0.0001f)
    }
}
