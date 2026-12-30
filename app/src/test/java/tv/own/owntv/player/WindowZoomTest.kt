package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class WindowZoomTest {
    private val cut = listOf(ZoomMode.FILL, ZoomMode.SCALE_135, ZoomMode.ORIGINAL)

    @Test
    fun `a small window shows the whole picture`() {
        for (zoom in cut) assertEquals(ZoomMode.FIT, zoom.inWindow(800f, 1920f))
    }

    @Test
    fun `the full screen keeps the zoom`() {
        for (zoom in cut) assertEquals(zoom, zoom.inWindow(1920f, 1920f))
    }

    @Test
    fun `a shape that stays in its window is kept`() {
        for (zoom in ZoomMode.entries - cut) assertEquals(zoom, zoom.inWindow(800f, 1920f))
    }

    @Test
    fun `an unmeasured window changes nothing`() = assertEquals(ZoomMode.FILL, ZoomMode.FILL.inWindow(800f, 0f))
}
