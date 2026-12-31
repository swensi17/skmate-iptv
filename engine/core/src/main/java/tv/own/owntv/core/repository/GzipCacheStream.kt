package tv.own.owntv.core.repository

import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.GZIPOutputStream

/**
 * Writes the guide cache compressed: a plain XMLTV feed of 50 MB takes about 5. A feed that already
 * arrives gzipped is written as it is, since the parser reading the cache back undoes one layer only.
 */
internal class GzipCacheStream(private val out: OutputStream) : OutputStream() {
    private var target: OutputStream? = null
    private val head = ByteArray(2)
    private var headSize = 0

    private fun decide(): OutputStream {
        target?.let { return it }
        val gzipped = headSize == 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte()
        val chosen = if (gzipped) out else QuickGzip(out)
        chosen.write(head, 0, headSize)
        target = chosen
        return chosen
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        var start = off
        var left = len
        while (target == null && headSize < 2 && left > 0) {
            head[headSize++] = b[start++]
            left--
        }
        if (target == null && headSize < 2) return
        if (left > 0) decide().write(b, start, left) else decide()
    }

    override fun flush() {
        target?.flush()
    }

    override fun close() {
        val t = target ?: if (headSize > 0) decide() else null
        if (t is GZIPOutputStream) t.finish()
        out.close()
    }

    /** The file lives an hour: a third more of it on disk costs less than the time of packing it tighter. */
    private class QuickGzip(out: OutputStream) : GZIPOutputStream(out, BUFFER) {
        init {
            def.setLevel(Deflater.BEST_SPEED)
        }
    }

    private companion object {
        const val BUFFER = 64 * 1024
    }
}
