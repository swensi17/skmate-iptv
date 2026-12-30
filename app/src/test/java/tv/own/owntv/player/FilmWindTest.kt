package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmWindTest {
    private val length = 100_000L

    @Test
    fun `presses to one side add up and the other side counts anew`() {
        val first = windOn(null, 10_000, 39_000, length)
        val second = windOn(first, 10_000, 40_000, length)
        assertEquals(20_000L to 59_000L, second.byMs to second.toMs)
        val back = windOn(second, -10_000, 41_000, length)
        assertEquals(-10_000L to 49_000L, back.byMs to back.toMs)
    }

    @Test
    fun `the place stays inside the film`() {
        assertEquals(0L, windOn(null, -10_000, 4_000, length).toMs)
        assertEquals(99_000L, windOn(null, 10_000, 95_000, length).toMs)
    }

    @Test
    fun `only a film of a known length is wound`() {
        assertTrue(windsFilm(hasArchive = false, isLive = false, duration = 1))
        assertFalse(windsFilm(hasArchive = false, isLive = false, duration = 0))
        assertFalse(windsFilm(hasArchive = true, isLive = false, duration = 1))
        assertFalse(windsFilm(hasArchive = false, isLive = true, duration = 1))
    }
}
