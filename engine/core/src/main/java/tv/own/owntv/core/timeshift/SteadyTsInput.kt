package tv.own.owntv.core.timeshift

import java.io.InputStream

/**
 * A saved copy as a player is given it: [source] with its clock made steady ([TsSteadyClock]). The files keep what the
 * provider sent. [hole] is asked after every read: how long after the first packet the bytes just read were saved, when
 * something is missing before them. What is not MPEG-TS goes through as it is.
 */
internal class SteadyTsInput(private val source: InputStream, private val hole: () -> Long?) : InputStream() {
    private val clock = TsSteadyClock()
    private val buffer = ByteArray(TsCutter.PACKET * PACKETS)
    private var from = 0
    private var ready = 0
    private var filled = 0
    private var isTs = true

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (from == ready) if (!fill()) return -1
        val n = minOf(len, ready - from)
        System.arraycopy(buffer, from, b, off, n)
        from += n
        return n
    }

    /** Reads once; what makes no whole packet yet waits for the rest of it. False at the end. */
    private fun fill(): Boolean {
        System.arraycopy(buffer, ready, buffer, 0, filled - ready)
        filled -= ready
        from = 0
        ready = 0
        val n = source.read(buffer, filled, buffer.size - filled)
        if (n < 0) {
            ready = filled
            return filled > 0
        }
        hole()?.let(clock::hole)
        filled += n
        while (isTs && ready + TsCutter.PACKET <= filled) {
            if (buffer[ready] != SYNC) break
            clock.packet(buffer, ready)
            ready += TsCutter.PACKET
        }
        if (ready < filled && buffer[ready] != SYNC) isTs = false
        if (!isTs) ready = filled
        return true
    }

    override fun close() = source.close()

    private companion object {
        const val SYNC: Byte = 0x47
        const val PACKETS = 348
    }
}
