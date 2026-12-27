package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnedByBackTest {
    private val keys = ReturnedByBack(windowMs = 2_000)
    private var closed = 0

    private fun press(nowMs: Long, back: Boolean = true): Boolean {
        val down = keys.takes(back, down = true, nowMs) { closed++ }
        val up = keys.takes(back, down = false, nowMs + 50) { closed++ }
        assertEquals("a key belongs to one side whole", down, up)
        return down
    }

    @Test
    fun `Back means nothing here until it led to the picture`() {
        assertFalse(press(100))
        assertEquals(0, closed)
    }

    @Test
    fun `the second Back in a row closes the app, once`() {
        keys.returned(1_000)
        assertTrue(press(1_500))
        assertEquals(1, closed)
        assertFalse(press(1_600))
        assertEquals(1, closed)
    }

    @Test
    fun `a later Back leaves the picture as always`() {
        keys.returned(1_000)
        assertFalse(press(3_100))
        assertEquals(0, closed)
    }

    @Test
    fun `another key between them takes the second Back away`() {
        keys.returned(1_000)
        assertFalse(press(1_200, back = false))
        assertFalse(press(1_400))
        assertEquals(0, closed)
    }

    @Test
    fun `a held Back closes on its release`() {
        keys.returned(1_000)
        repeat(3) { assertTrue(keys.takes(back = true, down = true, 1_300L + it) { closed++ }) }
        assertEquals(0, closed)
        assertTrue(keys.takes(back = true, down = false, 2_500) { closed++ })
        assertEquals(1, closed)
    }
}
