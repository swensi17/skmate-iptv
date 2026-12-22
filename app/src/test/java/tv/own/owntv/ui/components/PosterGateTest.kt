package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.ProgrammeArt

class PosterGateTest {
    private var time = 1_000L
    private val gate = PosterGate { time }
    private val art = ProgrammeArt("poster", "Film", 2020, "About", MetadataType.MOVIE)

    @Test
    fun `a poster shows at once only after it was loaded`() {
        assertNull(gate.atOnce(art))
        gate.loaded("poster")
        assertEquals(art, gate.atOnce(art))
    }

    @Test
    fun `three failures in a row rest the host and leave the text`() {
        repeat(PosterGate.FAILS_TO_REST - 1) { gate.failed() }
        assertFalse(gate.resting)
        gate.failed()
        assertTrue(gate.resting)
        assertEquals(art.copy(posterUrl = null), gate.atOnce(art))
        time += PosterGate.REST_MS
        assertFalse(gate.resting)
    }

    @Test
    fun `a loaded poster starts the count again`() {
        repeat(PosterGate.FAILS_TO_REST - 1) { gate.failed() }
        gate.loaded("other")
        gate.failed()
        assertFalse(gate.resting)
    }
}
