package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BufferingWatchTest {
    private val watch = BufferingWatch()

    /** The second of the first verdict, looking once a second for [seconds]. */
    private fun firstStuck(seconds: Int, loading: (Int) -> Boolean = { true }, percent: (Int) -> Float, shown: (Int) -> Int): Int? =
        (1..seconds).firstOrNull { watch.isStuck(it * 1_000L, loading(it), percent(it), shown(it)) }

    @Test
    fun `a buffer that stands still is noticed`() {
        assertEquals(21, firstStuck(60, percent = { 40f }, shown = { 12 }))
    }

    /** Said again a second later, it moved the reconnect a second further each time, and the channel never opened. */
    @Test
    fun `the reconnect it asks for is left to happen`() {
        val said = (1..60).filter { watch.isStuck(it * 1_000L, loading = true, buffered = 40f, shown = 12) }
        assertEquals(listOf(21, 41), said)
    }

    @Test
    fun `a slow connection is left alone`() {
        assertNull(firstStuck(90, percent = { it / 3f }, shown = { 12 }))
    }

    /** The system player says it in milliseconds: a second of video in ten, and then nothing more. */
    @Test
    fun `a buffer that grew and stopped is noticed`() {
        assertEquals(50, firstStuck(90, percent = { minOf(it / 10, 3) * 1_000f }, shown = { 12 }))
    }

    @Test
    fun `a picture that moves under the spinner is left alone`() {
        assertNull(firstStuck(90, percent = { 40f }, shown = { it }))
    }

    @Test
    fun `a channel that plays is left alone`() {
        assertNull(firstStuck(90, loading = { false }, percent = { 100f }, shown = { 12 }))
    }

    @Test
    fun `the next channel has all of its time`() {
        firstStuck(15, percent = { 40f }, shown = { 12 })
        watch.reset()
        assertEquals(21, firstStuck(60, percent = { 40f }, shown = { 12 }))
    }
}
