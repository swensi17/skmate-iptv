package tv.own.owntv.player

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VlcFontsTest {
    @get:Rule val home = TemporaryFolder()

    @Test
    fun `after an installation the picture waits until the fonts are read`() {
        val fonts = VlcFonts.under(home.root)
        assertFalse(fonts.ready)
        fonts.prepare { true }
        assertTrue(fonts.ready)
    }

    @Test
    fun `a list kept from before is good at once`() {
        File(home.root, ".cache/fontconfig").apply { mkdirs() }.resolve("3336a65c-x86_64.cache-7").writeText("")
        assertTrue(VlcFonts.under(home.root).ready)
    }

    @Test
    fun `a failure to read them holds nobody up`() {
        val fonts = VlcFonts.under(home.root)
        fonts.prepare { error("no fonts") }
        assertTrue(fonts.ready)
    }

    @Test
    fun `a channel opened before that goes to the player that needs no fonts`() {
        assertTrue(AutoPlayer.system(tunnel = false, remembered = false, fontsReady = false))
        assertFalse(AutoPlayer.system(tunnel = false, remembered = false, fontsReady = true))
        assertTrue(AutoPlayer.system(tunnel = false, remembered = true, fontsReady = true))
    }

    /** libVLC makes the list by itself only inside the first video output: somebody has to ask for it before. */
    @Test
    fun `the warm-up reads the fonts`() {
        val source = File("src/main/java/tv/own/owntv/player/SharedLibVlc.kt").readText()
        assertTrue("buildFontCache()" in source.substringAfter("fun warmUp"))
    }
}
