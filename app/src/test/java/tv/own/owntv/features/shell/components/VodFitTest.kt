package tv.own.owntv.features.shell.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VodFitTest {
    /** The foot of the first row of posters, its two lines and the ring round it included. */
    private fun foot(fit: VodFit, font: Float) =
        VodFit.HEADER + fit.hero + VOD_TOOL_H + 28f + fit.poster + 12f + 32f + (17f + 16f) * 1.35f * font

    @Test
    fun `at the usual size nothing changes`() {
        assertEquals(VodFit(464f, VodFit.POSTER), VodFit.of(1080f, 464f, 1f))
    }

    /** 1080 lines at 112 and 150 percent, 720 lines, and 1280x526 enlarged. */
    @Test
    fun `the first row of posters is whole at every size of the interface`() {
        listOf(1037f, 926f, 691f, 505f).forEach { height ->
            listOf(1f, 1.3f, 2f).forEach { font ->
                val fit = VodFit.of(height, 464f, font)
                assertTrue("$height lines, font $font: $fit", foot(fit, font) <= height + 0.5f)
            }
        }
    }

    @Test
    fun `no strip of a headline too low for a name`() {
        assertEquals(0f, VodFit.of(600f, 464f, 1f).hero)
    }
}
