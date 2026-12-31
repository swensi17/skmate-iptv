package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideSeenTest {
    private val seen = GuideSeen(
        "wants", "\"tag\"", "Mon", "10-20", readAt = NOW, programmesUntil = Long.MAX_VALUE, textsUntil = Long.MAX_VALUE, tidiedAt = NOW,
    )

    private fun enough(note: GuideSeen, wants: String? = "wants", now: Long = NOW + HOUR, textsTo: Long = NOW + 2 * DAY) =
        note.isEnough(wants, now, WEEK, textsTo)

    @Test
    fun `the same file for the same channels is enough`() {
        assertTrue(enough(seen))
        assertTrue("a file with nothing left out is enough the next day too", enough(seen, now = NOW + DAY))
    }

    @Test
    fun `other channels, days or guides above ask for a reading`() {
        assertFalse(enough(seen, wants = "other"))
        assertFalse("could not tell", enough(seen, wants = null))
    }

    @Test
    fun `days left out of it come in time`() {
        val cut = seen.copy(programmesUntil = NOW + WEEK)
        assertTrue(enough(cut))
        assertFalse(enough(cut, now = NOW + 2 * DAY))
    }

    @Test
    fun `a new day needs its texts`() {
        val cut = seen.copy(textsUntil = NOW + 2 * DAY)
        assertTrue(enough(cut))
        assertFalse(enough(cut, textsTo = NOW + 3 * DAY))
    }

    @Test
    fun `it is read whole now and then all the same`() {
        assertFalse(enough(seen, now = NOW + GuideSeen.TRUST_MS))
        assertFalse("the clock was moved back", enough(seen, now = NOW - 1))
    }

    @Test
    fun `a note reads back as written`() {
        assertEquals(seen, GuideSeen.read(seen.written()))
        assertNull(GuideSeen.read(null))
        assertNull(GuideSeen.read("half a note"))
    }

    @Test
    fun `the edge is the first thing left out`() {
        val edge = GuideEdge(programmesTo = 100, textsTo = 50)
        edge.see(40, hasText = true)
        edge.see(70, hasText = true)
        edge.see(60, hasText = false)
        edge.see(120, hasText = false)
        edge.see(110, hasText = false)
        assertEquals(110, edge.programmesUntil)
        assertEquals(70, edge.textsUntil)
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        const val WEEK = 7 * DAY
        const val NOW = 1_000 * DAY
    }
}
