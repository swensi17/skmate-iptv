package tv.own.owntv.features.title

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmTrailerTest {
    private fun running(from: Int = 0, to: Int, watch: ClipWatch = ClipWatch()) = watch.apply {
        quality(true)
        duration(120f)
        playing(true)
        for (tenth in from * 10..to * 10) second(tenth / 10f)
    }

    @Test
    fun `the clip is left before the cards and not before most of it was seen`() {
        assertEquals(99f, ClipWatch.leaveAt(120f), 0.01f)
        assertEquals("a short one", 21f, ClipWatch.leaveAt(30f), 0.01f)
        assertFalse(running(to = 98).over)
        assertTrue(running(to = 99).over)
        assertFalse("the still is back", running(to = 99).shown)
    }

    @Test
    fun `the clip's name over its first seconds is not shown`() {
        assertFalse(running(to = 3).shown)
        assertTrue(running(to = 4).shown)
    }

    @Test
    fun `after a stop the still stays until the pause sign has gone`() {
        val watch = running(to = 10)
        watch.playing(false)
        assertFalse(watch.shown)
        running(from = 10, to = 13, watch)
        assertFalse(watch.shown)
        running(from = 13, to = 14, watch)
        assertTrue(watch.shown)
    }

    @Test
    fun `a clip that is closed or stays small gives way`() {
        val silent = ClipWatch()
        assertFalse(silent.isUseless(sinceAskedMs = 11_000, sinceHeardMs = 0))
        assertTrue(silent.isUseless(sinceAskedMs = 12_000, sinceHeardMs = 0))
        val small = ClipWatch().apply { playing(true); second(9f) }
        assertFalse(small.shown)
        assertFalse(small.isUseless(sinceAskedMs = 20_000, sinceHeardMs = 13_000))
        assertTrue(small.isUseless(sinceAskedMs = 20_000, sinceHeardMs = 14_000))
        assertFalse(running(to = 5).isUseless(sinceAskedMs = 60_000, sinceHeardMs = 60_000))
    }

    /** A 480 by 360 frame lit but for [x] columns on each side and [y] lines above and below the 16:9 picture. */
    private fun frame(x: Int, y: Int, light: Int = GREY) = IntArray(ClipBands.WIDTH * ClipBands.HEIGHT) { i ->
        val inX = i % ClipBands.WIDTH in x until ClipBands.WIDTH - x
        val top = ClipBands.TOP + y
        if (inX && i / ClipBands.WIDTH in top until ClipBands.HEIGHT - top) light else NIGHT
    }

    @Test
    fun `black bands are measured and grown out of sight`() {
        assertEquals(Bands(0f, 0f), ClipBands.of(frame(0, 0)))
        assertEquals(Bands(0f, 0.1f), ClipBands.of(frame(0, 27)))
        assertEquals(Bands(0.125f, 0f), ClipBands.of(frame(60, 0)))
        assertNull(ClipBands.of(frame(0, 0, light = NIGHT)))
        assertEquals(1f, ClipBands.growOf(listOf(Bands(0f, 0f))), 0f)
        assertEquals(1.25f * 1.015f, ClipBands.growOf(listOf(Bands(0f, 0.1f), null)), 0.001f)
        assertEquals("a dark scene is no band", 1f, ClipBands.growOf(listOf(Bands(0f, 0.3f), Bands(0f, 0f))), 0f)
        assertEquals("never more than the widest film", 1.56f, ClipBands.growOf(listOf(Bands(0.4f, 0.4f))), 0f)
        assertEquals(1f, ClipBands.growOf(listOf(null)), 0f)
    }

    @Test
    fun `only a device that can afford it runs a trailer`() {
        val good = TrailerDevice(lowRam = false, memory = 3L shl 30, sdk = 30, webView = true)
        assertTrue(good.runs(choice = null, touch = true, metered = false))
        assertFalse("off on a TV until it is switched on", good.runs(choice = null, touch = false, metered = false))
        assertTrue(good.runs(choice = true, touch = false, metered = false))
        assertFalse(good.runs(choice = false, touch = true, metered = false))
        assertFalse(good.runs(choice = true, touch = true, metered = true))
        val little = good.copy(memory = 2L shl 30)
        val weak = listOf(good.copy(lowRam = true), little, good.copy(sdk = 25), good.copy(webView = false))
        assertTrue(weak.none { it.runs(choice = true, touch = true, metered = false) })
    }

    private companion object {
        const val GREY = 0xFF808080.toInt()
        const val NIGHT = 0xFF101010.toInt()
    }
}
