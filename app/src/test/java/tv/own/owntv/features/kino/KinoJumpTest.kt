package tv.own.owntv.features.kino

import org.junit.Assert.assertEquals
import org.junit.Test

class KinoJumpTest {
    @Test
    fun `a long list is jumped to its ends and its middle`() {
        assertEquals(listOf(0, 1500, 2999), KinoJump.entries.map { it.of(3000) })
        assertEquals(listOf(0, 0, 0), KinoJump.entries.map { it.of(1) })
        assertEquals("nothing to stand on yet", listOf(0, 0, 0), KinoJump.entries.map { it.of(0) })
    }
}
