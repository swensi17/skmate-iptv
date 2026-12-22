package tv.own.owntv.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockQueueTest {

    @Test
    fun `blocks are handed out in order until the file is covered`() {
        val queue = BlockQueue(from = 5, total = 25, blockBytes = 10)
        assertEquals(5L, queue.take())
        assertEquals(15L, queue.take())
        assertFalse(queue.hasMore)
        assertNull(queue.take())
    }

    @Test
    fun `returned blocks go first, the earliest of them before the rest`() {
        val queue = BlockQueue(from = 0, total = 100, blockBytes = 10)
        repeat(4) { queue.take() }
        queue.giveBack(0)
        queue.giveBack(20)
        assertEquals(0L, queue.take())
        assertEquals(20L, queue.take())
        assertEquals(40L, queue.take())
    }

    /** Two connections, the one with the block the writer needs is lost while the other has run ahead. */
    @Test
    fun `the connection left takes the missing block however many are waiting`() {
        val queue = BlockQueue(from = 0, total = 100, blockBytes = 10)
        repeat(5) { queue.take() }
        assertTrue(queue.mustWait(ready = 4, connections = 1))
        queue.giveBack(0)
        assertFalse(queue.mustWait(ready = 4, connections = 1))
        assertEquals(0L, queue.take())
        assertTrue(queue.mustWait(ready = 4, connections = 1))
    }

    @Test
    fun `a last block given back is still to be fetched`() {
        val queue = BlockQueue(from = 0, total = 10, blockBytes = 10)
        queue.take()
        queue.giveBack(0)
        assertTrue(queue.hasMore)
    }

    @Test
    fun `attempts without progress run out`() {
        val attempts = DownloadAttempts(max = 3, reached = 0)
        assertFalse(attempts.failed(1_000))
        assertFalse(attempts.failed(2_000))
        assertTrue(attempts.failed(3_000))
    }

    @Test
    fun `a download that keeps getting further keeps its attempts`() {
        val attempts = DownloadAttempts(max = 3, reached = 0)
        for (hour in 1L..20L) assertFalse(attempts.failed(hour * 500_000_000L))
        assertEquals(1, attempts.count)
    }

    /** A server without ranges starts over each time: the same bytes again are not progress. */
    @Test
    fun `starting over and failing at the same place is not progress`() {
        val attempts = DownloadAttempts(max = 3, reached = 0)
        assertFalse(attempts.failed(900_000_000L))
        assertFalse(attempts.failed(900_000_000L))
        assertTrue(attempts.failed(900_000_000L))
    }
}
