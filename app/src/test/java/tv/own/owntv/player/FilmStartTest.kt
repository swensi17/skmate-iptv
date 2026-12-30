package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmStartTest {
    private fun signs(isPlaying: Boolean, isBuffering: Boolean, length: Long = 0, ahead: Long = 0) =
        FilmSigns(isPlaying, isBuffering, length, ahead)

    @Test
    fun `the film before still plays for a moment`() {
        val rules = FilmStartRules()
        assertEquals(FilmStartRules.LEFTOVER_MS, rules.begunAfter(signs(isPlaying = true, isBuffering = false)))
        assertNull(rules.begunAfter(signs(isPlaying = false, isBuffering = true)))
        assertEquals(0L, rules.begunAfter(signs(isPlaying = true, isBuffering = false)))
    }

    @Test
    fun `playing with nothing to show is still the wait`() {
        assertNull(FilmStartRules().begunAfter(signs(isPlaying = true, isBuffering = true, length = 100_000)))
    }

    @Test
    fun `a film opened on pause does not wait for ever`() {
        val paused = signs(isPlaying = false, isBuffering = false, length = 100_000)
        assertEquals(FilmStartRules.LEFTOVER_MS, FilmStartRules().begunAfter(paused))
    }

    @Test
    fun `the light only grows and is never full before the picture`() {
        val steps = listOf(0L to 0L, 100_000L to 0L, 100_000L to 1_000L, 100_000L to 4_000L)
            .map { (length, ahead) -> signs(isPlaying = false, isBuffering = true, length, ahead) }
            .map { FilmStartRules.share(it) }
        assertEquals(steps.sorted().distinct(), steps)
        assertTrue(FilmStartRules.share(signs(isPlaying = false, isBuffering = true, 100_000, 60_000)) < 1f)
    }
}
