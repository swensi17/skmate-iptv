package tv.own.owntv.core.download

import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.atomic.AtomicLong

/**
 * Which block of a download is fetched next, shared by its connections. The file is written strictly in order, so a
 * block whose connection failed is handed out before any new one, the earliest first: it is the one the writer waits for.
 */
internal class BlockQueue(from: Long, private val total: Long, private val blockBytes: Long) {
    private val returned = ConcurrentSkipListSet<Long>()
    private val next = AtomicLong(from)

    val hasMore: Boolean get() = returned.isNotEmpty() || next.get() < total

    /** The start of the next block to fetch, or null when every block is taken. */
    fun take(): Long? = returned.pollFirst() ?: next.getAndAdd(blockBytes).takeIf { it < total }

    /** The block at [start] was not fetched after all. */
    fun giveBack(start: Long) {
        returned += start
    }

    /**
     * Whether a connection has to wait before it takes a block, with [ready] blocks fetched and not yet written. Memory
     * is the limit there, but never for a returned block: with the others waiting for the writer and the writer waiting
     * for that block, the download stood still for good.
     */
    fun mustWait(ready: Int, connections: Int): Boolean = returned.isEmpty() && ready >= connections + AHEAD_BLOCKS

    companion object {
        /** Blocks that may wait in memory beyond one per connection, for a slow block ahead of them. */
        const val AHEAD_BLOCKS = 2
    }
}

/**
 * The attempts of one download. They are counted since it last got further, not since it began: a film of several hours
 * may lose its connection many times and still be arriving.
 */
internal class DownloadAttempts(private val max: Int, private var reached: Long) {
    var count = 0
        private set

    /** An attempt ended with [bytes] on disk; true when there is no point in another one. */
    fun failed(bytes: Long): Boolean {
        if (bytes - reached >= PROGRESS_BYTES) {
            count = 0
            reached = bytes
        }
        count++
        return count >= max
    }

    private companion object {
        /** Less than this is a server that cuts every connection off at once, not a download under way. */
        const val PROGRESS_BYTES = 8L * 1024 * 1024
    }
}
