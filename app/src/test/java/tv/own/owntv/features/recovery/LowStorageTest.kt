package tv.own.owntv.features.recovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The start on a full box: the app's own cache makes room, and only a box that stays full gets the message. */
class LowStorageTest {
    private val gone = mutableListOf<String>()
    private var writes = 0

    private fun room(freeMb: Long, opensAfter: String?) = StartRoom(
        free = { freeMb * 1024 * 1024 },
        canWrite = { writes++; opensAfter == "" || opensAfter in gone },
        spare = listOf("pictures", "cache", "update").map { { gone += it } },
    )

    @Test
    fun `a box with plenty of room is not touched`() {
        assertTrue(room(4_000, opensAfter = null).enough())
        assertEquals(0, writes)
        assertTrue(gone.isEmpty())
    }

    @Test
    fun `little room that can be written to loses nothing`() {
        assertTrue(room(60, opensAfter = "").enough())
        assertTrue(gone.isEmpty())
    }

    @Test
    fun `the cache goes part by part, and only as much as is needed`() {
        assertTrue(room(60, opensAfter = "cache").enough())
        assertEquals(listOf("pictures", "cache"), gone)
    }

    @Test
    fun `free megabytes that cannot be written to are no room`() {
        assertFalse(room(63, opensAfter = null).enough())
        assertEquals(listOf("pictures", "cache", "update"), gone)
    }
}
