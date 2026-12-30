package tv.own.owntv.core.kino

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether YouTube opens here, by a small picture of it. */
class TubeGateTest {
    private var clock = 1_000L
    private var saved = false
    private var probes = 0
    private var isOnline = true
    private var probe: suspend () -> Boolean = { true }
    private val shut: suspend () -> Boolean = { throw IOException("closed") }

    private fun gate() = TubeGate(
        probe = {
            probes++
            probe()
        },
        reaches = { if (isOnline) true else throw IOException("no network") },
        saved = { saved },
        save = { saved = it },
        now = { clock },
        waitMs = 100,
        againMs = 20,
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    @Test
    fun `open while it answers, and not asked again for ten minutes`() = runBlocking {
        val gate = gate()
        gate.look()
        gate.look()
        assertFalse(gate.isClosed.value)
        assertEquals(1, probes)
        clock += 11 * 60_000L
        gate.look()
        assertEquals(2, probes)
    }

    @Test
    fun `an error of the device's own network code is a silence and not a crash`() = runBlocking {
        for (error in listOf(SecurityException("no"), IllegalStateException("no"), NullPointerException("ssl_session"))) {
            saved = false
            probe = { throw error }
            val gate = gate()
            gate.look()
            assertTrue(gate.isClosed.value)
        }
    }

    @Test
    fun `closed after two silences while the catalogue answers, and so at the next start`() = runBlocking {
        for (word in listOf<suspend () -> Boolean>(shut, { awaitCancellation() }, { false })) {
            saved = false
            probes = 0
            probe = word
            val gate = gate()
            gate.look()
            assertTrue(gate.isClosed.value)
            assertEquals(2, probes)
            assertTrue(gate().isClosed.value)
        }
    }

    @Test
    fun `one failure closes nothing`() = runBlocking {
        probe = { if (probes == 1) throw IOException("lost") else true }
        val gate = gate()
        gate.look()
        assertFalse(gate.isClosed.value)
    }

    @Test
    fun `without the network the last word stays, and it is asked again`() = runBlocking {
        isOnline = false
        probe = shut
        for (word in listOf(false, true)) {
            saved = word
            val gate = gate()
            gate.look()
            gate.silent()
            assertEquals(word, gate.isClosed.value)
            probes = 0
            gate.look()
            assertEquals("asked again", 2, probes)
        }
    }

    @Test
    fun `another network is asked at once, and one answer opens it`() = runBlocking {
        probe = shut
        val gate = gate()
        gate.look("100")
        gate.look("100")
        assertEquals(2, probes)
        probe = { true }
        gate.look("101")
        assertFalse(gate.isClosed.value)
        assertFalse(saved)
    }

    @Test
    fun `its silent player closes it, one that plays opens it`() {
        val gate = gate()
        gate.silent()
        assertTrue(gate.isClosed.value)
        gate.played()
        assertFalse(gate.isClosed.value)
    }

    @Test
    fun `in the hall a closed site is asked again till it opens`() = runBlocking {
        saved = true
        probe = { probes > 4 }
        val gate = gate()
        val again = launch { gate.recheck() }
        withTimeout(5_000) { gate.isClosed.first { !it } }
        val asked = probes
        delay(100)
        assertEquals("an open one is left alone", asked, probes)
        again.cancel()
    }
}
