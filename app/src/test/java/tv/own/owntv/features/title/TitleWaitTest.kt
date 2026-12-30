package tv.own.owntv.features.title

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TitleWaitTest {
    @Test
    fun `the marks to come leave the known one its place`() {
        assertEquals(listOf(150, 76, 150), waitingMarks(known = false))
        assertEquals(listOf(76, 150), waitingMarks(known = true))
    }

    @Test
    fun `a page that waits says nothing it does not know`() {
        val ui = TitleUi("Film", waits = true)
        assertFalse(ui.hasDetails)
        assertEquals("", ui.origin)
    }
}
