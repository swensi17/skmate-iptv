package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.away.AwayCard
import tv.own.owntv.features.mobile.away.awayLine
import tv.own.owntv.features.mobile.away.cornerRatio
import tv.own.owntv.features.mobile.away.sounds
import tv.own.owntv.ui.theme.Leaving
import tv.own.owntv.ui.theme.leavingOf

class AwayTest {
    @Test
    fun `the window already on stays on and the sound is only by choice`() {
        assertEquals(Leaving.WINDOW, leavingOf(corner = true, sound = false))
        assertEquals(Leaving.STOP, leavingOf(corner = false, sound = false))
        assertEquals(Leaving.SOUND, leavingOf(corner = false, sound = true))
    }

    @Test
    fun `the window takes the shape of the picture within what Android allows`() {
        assertEquals(1_778 to 1_000, cornerRatio(16f / 9f))
        assertEquals(1_778 to 1_000, cornerRatio(null))
        assertEquals(1_778 to 1_000, cornerRatio(Float.NaN))
        assertEquals(1_333 to 1_000, cornerRatio(4f / 3f))
        val (wide, base) = cornerRatio(4f)
        assertTrue(wide.toFloat() / base < 2.39f)
        val (narrow, same) = cornerRatio(0.2f)
        assertTrue(narrow.toFloat() / same > 1f / 2.39f)
    }

    @Test
    fun `a hidden channel leaves nothing of itself`() {
        val card = AwayCard.hidden(steps = true)
        assertNull(card.title)
        assertNull(card.line)
        assertNull(card.logo)
    }

    @Test
    fun `the archive is named by its own programme`() {
        assertEquals("News", awayLine("One", archive = true, meta = "News" to null, recorded = "Film", onAir = "Now"))
        assertEquals("News", awayLine("One", archive = true, meta = "One" to "News", recorded = null, onAir = "Now"))
        assertEquals("Now", awayLine("One", archive = false, meta = "One" to null, recorded = null, onAir = "Now"))
    }

    @Test
    fun `paused or failed is not worth going on for, a call is`() {
        assertTrue(sounds(playing = true, buffering = false, failed = false, interrupted = false))
        assertTrue(sounds(playing = false, buffering = true, failed = false, interrupted = false))
        assertTrue(sounds(playing = false, buffering = false, failed = false, interrupted = true))
        assertFalse(sounds(playing = false, buffering = false, failed = false, interrupted = false))
        assertFalse(sounds(playing = false, buffering = true, failed = true, interrupted = false))
    }
}
