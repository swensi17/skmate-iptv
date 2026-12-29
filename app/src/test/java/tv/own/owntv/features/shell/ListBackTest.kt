package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ListBackTest {

    private fun back(sinceLastMs: Long = 60_000, toChannel: Boolean = true, waits: Boolean = true) =
        listBack(sinceLastMs, windowMs = 2_000, toChannel) { waits }

    @Test
    fun `Back returns to the channel that was on`() = assertEquals(ListBack.TO_CHANNEL, back())

    @Test
    fun `set to close the app, the first Back asks and the second closes it`() {
        assertEquals(ListBack.ASK_AGAIN, back(toChannel = false))
        assertEquals(ListBack.CLOSE_APP, back(sinceLastMs = 500, toChannel = false))
    }

    @Test
    fun `with no channel to return to it asks as well`() = assertEquals(ListBack.ASK_AGAIN, back(waits = false))

    @Test
    fun `set to close the app, the channel is not opened by the question itself`() {
        var opened = false
        listBack(sinceLastMs = 60_000, windowMs = 2_000, toChannel = false) { opened = true; true }
        assertFalse(opened)
    }
}
