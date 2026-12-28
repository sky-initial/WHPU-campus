package com.zzupocket.app.ui.schedule

import androidx.compose.ui.graphics.Color
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.prefs.CoursePalettePreset
import com.zzupocket.app.domain.PlanColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseStylePaletteTest {

    @Test
    fun `preset swatches provide 24 distinct colors`() {
        assertEquals(24, COURSE_COLOR_SWATCHES.size)
        assertEquals(24, COURSE_COLOR_SWATCHES.map { it.id }.distinct().size)
        assertEquals(24, COURSE_COLOR_SWATCHES.map { it.argb }.distinct().size)
    }

    @Test
    fun `parses hex rgb, argb, legacy PlanColor names, and swatch ids`() {
        assertEquals(0xFFE84A69L, parseCourseColorArgb("#E84A69"))
        assertEquals(0xFF3E7BFAL, parseCourseColorArgb("#803E7BFA"))
        assertEquals(PlanColor.BLUE.argb, parseCourseColorArgb("BLUE"))
        assertEquals(0xFF2CB589L, parseCourseColorArgb("emerald"))
        assertNull(parseCourseColorArgb(null))
        assertNull(parseCourseColorArgb(""))
        assertNull(parseCourseColorArgb("not-a-color"))
        assertEquals("#E84A69", formatHexRgb(0xFFE84A69L))
    }

    @Test
    fun `hsl and rgb round-trip stays accurate`() {
        val samples = listOf(0xFFE84A69L, 0xFF2CB589L, 0xFF3E7BFAL, 0xFFF08A24L, 0xFF7B61FFL)
        samples.forEach { argb ->
            val (h, s, l) = rgbToHsl(argb)
            val back = hslToArgb(h, s, l)
            val dr = kotlin.math.abs(((argb shr 16) and 0xFF) - ((back shr 16) and 0xFF))
            val dg = kotlin.math.abs(((argb shr 8) and 0xFF) - ((back shr 8) and 0xFF))
            val db = kotlin.math.abs((argb and 0xFF) - (back and 0xFF))
            assertTrue("HSL roundtrip drift too large for ${formatHexRgb(argb)}", dr <= 2 && dg <= 2 && db <= 2)
        }
    }

    @Test
    fun `contentColorsForBackground selects dark ink on light colors and white on dark colors`() {
        val (lightTitle, _) = contentColorsForBackground(0xFFFFF0C2L) // 浅奶油黄
        assertTrue(lightTitle != Color.White)

        val (darkTitle, _) = contentColorsForBackground(0xFF1F3861L) // 深钴蓝
        assertEquals(Color.White, darkTitle)
    }

    @Test
    fun `all palette presets resolve colors and 6 preview swatches cleanly`() {
        for (preset in CoursePalettePreset.entries) {
            for (dark in listOf(false, true)) {
                val (bg, title, sub) = resolvePaletteCourseColors("CS101", AppVisualStyle.TACTILE, preset, dark)
                assertNotNull(bg)
                assertNotNull(title)
                assertNotNull(sub)
                val preview = palettePreviewSwatches(preset, AppVisualStyle.TACTILE, dark)
                assertEquals(6, preview.size)
            }
        }
    }
}
