package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.player.ZoomMode

class SiteFrameTest {
    /** What is seen: the box as it is drawn. */
    private fun seen(wide: Float, tall: Float, zoom: ZoomMode) =
        sitePicture(wide, tall, zoom).let { it.width * it.across to it.height * it.down }

    @Test
    fun `a television is filled by the picture as it is`() {
        listOf(ZoomMode.FIT, ZoomMode.ORIGINAL, ZoomMode.FORCE_16_9, ZoomMode.STRETCH).forEach {
            val (w, h) = seen(1920f, 1080f, it)
            assertEquals(1920f, w, 0.5f)
            assertEquals(1080f, h, 0.5f)
        }
    }

    @Test
    fun `a long phone keeps the picture whole and stretches it when asked`() {
        val (w, h) = seen(2400f, 1080f, ZoomMode.FIT)
        assertEquals(1920f, w, 0.5f)
        assertEquals(1080f, h, 0.5f)
        assertEquals(2400f, seen(2400f, 1080f, ZoomMode.STRETCH).first, 0.5f)
    }

    @Test
    fun `a forced aspect has its shape and stays inside`() {
        mapOf(ZoomMode.FORCE_4_3 to 4f / 3f, ZoomMode.FORCE_239 to 2.39f).forEach { (zoom, aspect) ->
            val (w, h) = seen(1920f, 1080f, zoom)
            assertEquals(aspect, w / h, 0.01f)
            assertTrue(w <= 1920.5f && h <= 1080.5f)
        }
    }

    @Test
    fun `larger ones go over the edges the same way in both directions`() {
        val near = sitePicture(1920f, 1080f, ZoomMode.FILL)
        assertEquals(near.across, near.down)
        assertTrue(near.across > 1f && sitePicture(1920f, 1080f, ZoomMode.SCALE_135).across > near.across)
    }
}
