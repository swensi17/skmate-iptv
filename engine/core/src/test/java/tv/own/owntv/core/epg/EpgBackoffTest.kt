package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.network.HttpClient
import java.io.IOException

/** A guide server that answers 429 is left alone for as long as it asks, across restarts. */
class EpgBackoffTest {

    private val now = 1_784_116_800_000L // Wed, 15 Jul 2026 12:00:00 GMT
    private val minute = 60_000L

    @Test
    fun `retry-after is read as seconds or as a date`() {
        assertEquals(120_000L, EpgBackoff.parseRetryAfter("120", now))
        assertEquals(30 * minute, EpgBackoff.parseRetryAfter("Wed, 15 Jul 2026 12:30:00 GMT", now))
        assertEquals(0L, EpgBackoff.parseRetryAfter("Wed, 15 Jul 2026 11:00:00 GMT", now))
        assertNull(EpgBackoff.parseRetryAfter(null, now))
        assertNull(EpgBackoff.parseRetryAfter("soon", now))
        assertNull(EpgBackoff.parseRetryAfter("-5", now))
    }

    @Test
    fun `the server's own wait wins, within a minute and a day`() {
        assertEquals(now + 40 * minute, EpgBackoff.retryAt(now, 40 * minute, failures = 5))
        assertEquals(now + minute, EpgBackoff.retryAt(now, 0L, failures = 0))
        assertEquals(now + 24 * 60 * minute, EpgBackoff.retryAt(now, 90L * 24 * 60 * minute, failures = 0))
    }

    @Test
    fun `without one the wait doubles from 15 minutes to 12 hours`() {
        val waits = (0..7).map { (EpgBackoff.retryAt(now, null, it) - now) / minute }
        assertEquals(listOf(15L, 30L, 60L, 120L, 240L, 480L, 720L, 720L), waits)
    }

    @Test
    fun `a source is held until its moment, and not after a clock change`() {
        assertTrue(EpgBackoff.isHeld(now + 1, now))
        assertFalse(EpgBackoff.isHeld(now, now))
        assertFalse(EpgBackoff.isHeld(null, now))
        assertFalse(EpgBackoff.isHeld(now + 48 * 60 * minute, now))
    }

    @Test
    fun `only a refusal that asks for a pause counts`() {
        assertTrue(EpgBackoff.isPause(HttpClient.HttpStatusException(429, "HTTP 429")))
        assertTrue(EpgBackoff.isPause(HttpClient.HttpStatusException(503, "HTTP 503", retryAfterMs = 1_000L)))
        assertFalse(EpgBackoff.isPause(HttpClient.HttpStatusException(503, "HTTP 503")))
        assertFalse(EpgBackoff.isPause(IOException("timeout")))
    }

    @Test
    fun `the wait survives being written down`() {
        val held = EpgSource(id = -1, name = "Guide", url = "https://a.example/e.xml", retryAt = now, refusals = 2)
        assertEquals(listOf(held), EpgSourceJson.parse(EpgSourceJson.write(listOf(held))))
        val free = held.copy(retryAt = null, refusals = 0)
        assertEquals(listOf(free), EpgSourceJson.parse(EpgSourceJson.write(listOf(free))))
    }
}
