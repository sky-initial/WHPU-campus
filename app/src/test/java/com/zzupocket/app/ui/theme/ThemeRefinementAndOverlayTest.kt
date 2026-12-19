package com.zzupocket.app.ui.theme

import androidx.compose.ui.graphics.luminance
import com.zzupocket.app.ui.web.WebViewOverlayClampFix
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeRefinementAndOverlayTest {

    @Test
    fun lightSchemeKeepsCardSurfaceBrighterThanCanvasBackground() {
        val base = MaterialYouScheme.fromSeed(seedArgb = 0xFF006A6A.toInt(), dark = false)
        val refined = refineColorScheme(base, dark = false)
        assertTrue(
            "Light mode card surfaceContainerLowest should stand out cleanly above background",
            refined.surfaceContainerLowest.luminance() > refined.background.luminance(),
        )
    }

    @Test
    fun darkSchemeUsesDeepGraphiteCanvasWithElevatedCardSurface() {
        val base = MaterialYouScheme.fromSeed(seedArgb = 0xFF3F51B5.toInt(), dark = true)
        val refined = refineColorScheme(base, dark = true)
        assertTrue(
            "Dark mode canvas background should be deep obsidian-graphite",
            refined.background.luminance() < 0.03f,
        )
        assertTrue(
            "Dark mode card surfaceContainer should be visibly elevated above obsidian background",
            refined.surfaceContainer.luminance() > refined.background.luminance(),
        )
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
