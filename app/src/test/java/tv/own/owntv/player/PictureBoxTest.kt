package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Every shape of the picture changes it, also on a stream that never says its size. */
class PictureBoxTest {
    private fun box(mode: ZoomMode, aspect: Float?) = mode.pictureBox(aspect, WIDTH, HEIGHT)

    private fun assertBox(width: Float, height: Float, actual: PictureBox?) {
        assertEquals(width, actual!!.width, 1f)
        assertEquals(height, actual.height, 1f)
    }

    @Test
    fun `a shape chosen by its numbers needs no size of the video`() {
        for (aspect in listOf(null, 0f, Float.NaN, 4f / 3f, 1.78f)) {
            assertBox(1920f, 1080f, box(ZoomMode.FORCE_16_9, aspect))
            assertBox(1440f, 1080f, box(ZoomMode.FORCE_4_3, aspect))
            assertBox(1920f, 803f, box(ZoomMode.FORCE_239, aspect))
            assertNull("stretched over the window", box(ZoomMode.STRETCH, aspect))
        }
    }

    @Test
    fun `without a size the enlarged shapes take the window's`() {
        assertBox(2304f, 1296f, box(ZoomMode.FILL, null))
        assertBox(2592f, 1458f, box(ZoomMode.SCALE_135, null))
        assertNull(box(ZoomMode.FIT, null))
        assertNull(box(ZoomMode.ORIGINAL, null))
    }

    @Test
    fun `with a size they grow from the whole picture`() {
        assertBox(1440f, 1080f, box(ZoomMode.FIT, 4f / 3f))
        assertBox(1728f, 1296f, box(ZoomMode.FILL, 4f / 3f))
        assertBox(1944f, 1458f, box(ZoomMode.SCALE_135, 4f / 3f))
        assertBox(1920f, 800f, box(ZoomMode.FIT, 2.4f))
    }

    @Test
    fun `no two shapes look alike on a video of no size`() {
        val whole = PictureBox(WIDTH, HEIGHT)
        val changed = listOf(ZoomMode.FILL, ZoomMode.SCALE_135, ZoomMode.FORCE_4_3, ZoomMode.FORCE_239)
        for (mode in changed) assertNotEquals(mode.name, whole, box(mode, null))
        assertEquals(changed.size, changed.map { box(it, null) }.distinct().size)
    }

    @Test
    fun `an unmeasured window is filled`() = assertNull(ZoomMode.FILL.pictureBox(1.78f, 0f, 0f))

    private companion object {
        const val WIDTH = 1920f
        const val HEIGHT = 1080f
    }
}
