package com.zzupocket.app.ui.theme

import androidx.compose.ui.graphics.luminance
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.ui.web.WebViewOverlayClampFix
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeRefinementAndOverlayTest {

    @Test
    fun allVisualStylesMaintainReadableSurfaceContrastInLightAndDarkModes() {
        val lightBase = MaterialYouScheme.fromSeed(seedArgb = 0xFF006A6A.toInt(), dark = false)
        val darkBase = MaterialYouScheme.fromSeed(seedArgb = 0xFF3F51B5.toInt(), dark = true)

        AppVisualStyle.entries.forEach { style ->
            val light = refineColorScheme(lightBase, dark = false, style = style)
            assertTrue(
                "$style light card surfaceContainerLowest should stand out cleanly above background",
                light.surfaceContainerLowest.luminance() > light.background.luminance(),
            )
            val dark = refineColorScheme(darkBase, dark = true, style = style)
            assertTrue(
                "$style dark canvas background should remain deep",
                dark.background.luminance() < 0.03f,
            )
            assertTrue(
                "$style dark card surfaceContainer should be visibly elevated above background",
                dark.surfaceContainer.luminance() > dark.background.luminance(),
            )
        }
    }

    @Test
    fun overlayClampScriptGuardsTopOverflowWithoutTouchingCredentials() {
        val script = WebViewOverlayClampFix.JS
        assertTrue(script.contains("MutationObserver"))
        assertTrue(script.contains("rect.top < 12"))
        assertTrue(script.contains("visualViewport"))
        assertTrue("Script must never access password inputs", !script.contains("password"))
    }
}
