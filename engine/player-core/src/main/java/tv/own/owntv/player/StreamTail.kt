package tv.own.owntv.player

import java.io.OutputStream
import tv.own.owntv.core.timeshift.TsCutter

/**
 * The newest seconds of a live MPEG-TS stream, kept in memory and always starting on a key picture: what a player
 * needs to show the channel at once. Fed by one thread; once [take]n it is a pipe, and one other thread drains it
 * into the player ([copyTo]) while the stream goes on.
 *
 * [keepMs]: the start is the newest key picture with this much of the stream behind it; what came before is dropped.
 */
internal class StreamTail(private val keepMs: Long, private val maxBytes: Int) {

    private class Chunk(val data: ByteArray) { var size = 0 }

    private class Piece(val onKey: Boolean) {
        val chunks = ArrayDeque<Chunk>()
        var ms = 0L
        val bytes: Int get() = chunks.sumOf { it.size }
    }

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") // wait/notifyAll need a java.lang.Object
    private val lock = Object()
    private val pieces = ArrayDeque<Piece>()
    private var held = 0
    private var taken = false
    private var closed = false

    private val cutter = TsCutter(targetMs = MIN_PIECE_MS)
    private val sink = object : TsCutter.Sink {
        override fun write(bytes: ByteArray, offset: Int, length: Int) = append(bytes, offset, length)
        override fun cut(durationMs: Long) = next(durationMs)
    }

    /** False once the bytes have turned out not to be MPEG-TS, or too many to keep. */
    val usable: Boolean
        get() = synchronized(lock) { !closed && (cutter.synced || cutter.discardedBytes < NOT_TS_BYTES) }

    /** There is a key picture to start on. */
    val startable: Boolean get() = synchronized(lock) { pieces.firstOrNull()?.onKey == true && !closed }

    /** One lock for the whole read: the player is handed what came in one stretch, not packet by packet. */
    fun feed(bytes: ByteArray, length: Int) {
        synchronized(lock) { cutter.feed(bytes, 0, length, sink) }
    }

    private fun append(bytes: ByteArray, offset: Int, length: Int) {
        synchronized(lock) {
            // The player reads no further (paused): the provider waits as it would on the player's own connection.
            while (taken && held > maxBytes && !closed) lock.wait()
            if (closed) return
            if (pieces.isEmpty()) pieces.addLast(Piece(onKey = false))
            val piece = pieces.last()
            val chunk = piece.chunks.lastOrNull()?.takeIf { it.data.size - it.size >= length }
                ?: Chunk(ByteArray(CHUNK_BYTES)).also(piece.chunks::addLast)
            System.arraycopy(bytes, offset, chunk.data, chunk.size, length)
            chunk.size += length
            held += length
            if (!taken && held > maxBytes) closeLocked()
            lock.notifyAll()
        }
    }

    private fun next(durationMs: Long) {
        synchronized(lock) {
            pieces.lastOrNull()?.ms = durationMs
            pieces.addLast(Piece(onKey = cutter.cutOnKey))
            while (!taken && pieces.size > 1 && (!pieces.first().onKey || pieces.drop(1).sumOf { it.ms } >= keepMs)) {
                held -= pieces.removeFirst().bytes
            }
        }
    }

    /** From now on nothing is dropped: a player reads it from the start. */
    fun take() {
        synchronized(lock) { taken = true }
    }

    /** Everything kept, then the stream as it comes, until it ends or [out] is closed. */
    fun copyTo(out: OutputStream) {
        while (true) {
            val chunk = nextChunk() ?: return
            out.write(chunk.data, 0, chunk.size)
        }
    }

    /** The next stretch to play, waiting for it; null at the end. */
    private fun nextChunk(): Chunk? {
        synchronized(lock) {
            var chunk = pollLocked()
            while (chunk == null && !closed) {
                lock.wait()
                chunk = pollLocked()
            }
            return chunk
        }
    }

    private fun pollLocked(): Chunk? {
        while (pieces.size > 1 && pieces.first().chunks.isEmpty()) pieces.removeFirst()
        val chunk = pieces.firstOrNull()?.chunks?.removeFirstOrNull() ?: return null
        held -= chunk.size
        lock.notifyAll()
        return chunk
    }

    fun close() {
        synchronized(lock) { closeLocked() }
    }

    /** Nothing more comes; a player still reads what is here, a tail nobody took is let go. */
    private fun closeLocked() {
        closed = true
        if (!taken) { pieces.clear(); held = 0 }
        lock.notifyAll()
    }

    private companion object {
        /** Every key picture may start a piece; two closer than this are one. */
        const val MIN_PIECE_MS = 200L
        const val CHUNK_BYTES = 32 * 1024
        const val NOT_TS_BYTES = 64 * 1024L
    }
}
