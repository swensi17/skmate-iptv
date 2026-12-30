package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.LiveStageWidths

class PreviewSizeTest {
    @Test
    fun `each size is a row of widths the settings can keep, and is read back as itself`() {
        PreviewSize.entries.forEach { size ->
            val widths = size.into(LiveStageWidths(sheet = 30, list = 80, preview = 20))
            assertTrue(widths.isValid)
            assertEquals(30, widths.sheet)
            assertEquals(size, PreviewSize.of(widths))
        }
    }

    @Test
    fun `the design's own widths and a hidden window are the usual size`() {
        assertEquals(PreviewSize.NORMAL, PreviewSize.of(null))
        assertEquals(PreviewSize.NORMAL, PreviewSize.of(LiveStageWidths(sheet = 25, list = 100, preview = 0)))
    }
}
