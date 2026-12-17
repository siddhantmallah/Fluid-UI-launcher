package app.kite.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietInkTest {
    // The wallpaper from the report: a bright rainbow over dark blue clouds.
    @Test fun brightWallpaperGetsAStrongerVeil() {
        val bright = QuietInk.of(listOf(0xFF1D4E89.toInt(), 0xFFE98BB0.toInt()), brightest = 0.7f, darkest = 0.03f, preferDark = false)
        val dim = QuietInk.of(listOf(0xFF1D4E89.toInt()), brightest = 0.08f, darkest = 0.01f, preferDark = false)
        assertTrue("${bright.veilAlpha} ${dim.veilAlpha}", bright.veilAlpha > dim.veilAlpha)
        assertTrue(bright.light && dim.light)
    }

    @Test fun paleWallpaperCanUseDarkText() {
        val ink = QuietInk.of(listOf(0xFFEFE4D2.toInt()), brightest = 0.9f, darkest = 0.5f, preferDark = true)
        assertTrue(!ink.light)
    }

    @Test fun greyWallpaperStaysGrey() {
        val ink = QuietInk.of(listOf(0xFF808080.toInt()), brightest = 0.3f, darkest = 0.1f, preferDark = false)
        assertEquals(ink.accent.red, ink.accent.blue, 0.01f)
    }
}
