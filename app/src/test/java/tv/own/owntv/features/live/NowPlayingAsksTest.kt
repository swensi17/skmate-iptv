package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class NowPlayingAsksTest {
    @Test
    fun `a second list reads only what the first is not reading`() {
        val asks = NowPlayingAsks()
        assertEquals(setOf(1L, 2L), asks.claim(listOf(1L, 2L)))
        assertEquals(setOf(3L), asks.claim(listOf(2L, 3L)))
    }

    @Test
    fun `a finished read may be asked for again`() {
        val asks = NowPlayingAsks()
        val first = asks.claim(listOf(1L))
        asks.done(first)
        assertEquals(setOf(1L), asks.claim(listOf(1L)))
    }

    @Test
    fun `nothing is held back after the guide changed`() {
        val asks = NowPlayingAsks()
        asks.claim(listOf(1L, 2L))
        asks.clear()
        assertEquals(setOf(1L, 2L), asks.claim(listOf(1L, 2L)))
    }
}
