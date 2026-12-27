package tv.own.owntv.features.drm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrmRestTest {
    private var now = 1_000_000L
    private val rest = DrmRest { now }
    private val on = DrmPlay("playing", 5, "~all")

    private fun watching() {
        rest.over(false)
        rest.plays(on)
        now += 60_000
    }

    @Test fun `goes when memory is short and nobody has touched the remote for a minute`() {
        watching()
        assertFalse(rest.mayGo(low = false))
        assertTrue(rest.mayGo(low = true))
        rest.touch()
        assertFalse(rest.mayGo(low = true))
        now += 59_000
        assertFalse(rest.mayGo(low = true))
        now += 1_000
        assertTrue(rest.mayGo(low = true))
    }

    @Test fun `never with a list open, a pause, an error or nothing on`() {
        watching()
        rest.over(true)
        now += 600_000
        assertFalse(rest.mayGo(low = true))
        rest.over(false)
        now += 600_000
        for (p in listOf(on.copy(paused = true), on.copy(phase = "failed"), DrmPlay("idle", null, "~all"))) {
            rest.plays(p)
            assertTrue(rest.needed)
            assertFalse(rest.mayGo(low = true))
        }
        rest.plays(on)
        assertFalse(rest.needed)
        assertTrue(rest.mayGo(low = true))
    }

    @Test fun `remembers that the system asked until the page may go, and forgets it over a list`() {
        rest.over(false)
        rest.plays(on)
        rest.asked()
        assertFalse(rest.mayGo(low = false))
        now += 60_000
        assertTrue(rest.mayGo(low = false))
        assertFalse(rest.mayGo(low = false))
        rest.asked()
        rest.over(true)
        assertFalse(rest.mayGo(low = false))
        rest.over(false)
        now += 60_000
        assertFalse(rest.mayGo(low = false))
    }

    @Test fun `keeps what is pressed while the page comes back, a held key once`() {
        rest.keep("ok", down = true, repeat = false)
        rest.keep("ok", down = true, repeat = true)
        rest.keep("ok", down = false, repeat = false)
        assertEquals(listOf("ok" to true, "ok" to false), rest.kept())
        assertTrue(rest.kept().isEmpty())
    }

    @Test fun `the page says whether something of it is over the picture`() {
        val bare = """{"t":"picture","box":null,"open":false,"width":9,"height":5}"""
        assertEquals(DrmAsk.Picture(null, false), DrmAsk.of(bare))
        assertEquals(DrmAsk.Picture(null, true), DrmAsk.of(bare.replace("false", "true")))
    }
}
