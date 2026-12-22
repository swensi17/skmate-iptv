package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearestRowTest {
    @Test
    fun `the row that took the place of the removed one is the one`() {
        assertEquals(5, nearestTo(5, 10) { true })
        assertEquals("the last one was removed", 9, nearestTo(10, 10) { true })
    }

    @Test
    fun `rows not read yet are passed over, the nearest read one is taken`() {
        assertEquals(302, nearestTo(300, 1000) { it >= 302 })
        assertEquals(298, nearestTo(300, 1000) { it == 298 || it == 302 })
        assertNull(nearestTo(3, 10) { false })
        assertNull(nearestTo(0, 0) { true })
    }
}
