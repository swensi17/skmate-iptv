package tv.own.owntv.core.repository

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.parser.M3uParser

/** The sum of a file taken while something else reads it, and closes it when done. */
class ReadSummedTest {
    private val list = "#EXTM3U\n#EXTINF:-1,One\nhttp://example.test/1.ts\n#EXTINF:-1,Two\nhttp://example.test/2.ts\n".toByteArray()
    private val marks = FeedMarks()

    /** As a connection's stream: nothing can be read once it is closed. */
    private class Connection(input: InputStream) : FilterInputStream(input) {
        var closed = false

        override fun read(): Int = open { super.read() }

        override fun read(b: ByteArray, off: Int, len: Int): Int = open { super.read(b, off, len) }

        override fun close() {
            closed = true
            super.close()
        }

        private fun open(read: () -> Int): Int = if (closed) throw IOException("closed") else read()
    }

    private fun gzip(bytes: ByteArray) = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    private fun sumOf(bytes: ByteArray) = SummedStream(ByteArrayInputStream(bytes)).also { it.readBytes() }.sum()

    private fun channelsIn(input: InputStream): Int = runBlocking {
        var channels = 0
        readSummed(input, marks) { from -> M3uParser().parse(from) { channels++ } }
        channels
    }

    @Test
    fun `the playlist's reader closes the stream and the sum is still of the whole file`() {
        assertEquals(2, channelsIn(Connection(ByteArrayInputStream(list))))
        assertEquals(sumOf(list), marks.sum)
    }

    @Test
    fun `a gzipped playlist is summed as it came`() {
        val packed = gzip(list)
        assertEquals(2, channelsIn(Connection(ByteArrayInputStream(packed))))
        assertEquals(sumOf(packed), marks.sum)
    }

    @Test
    fun `an empty file has a sum too`() {
        assertEquals(0, channelsIn(Connection(ByteArrayInputStream(ByteArray(0)))))
        assertNotNull(marks.sum)
    }

    @Test
    fun `whoever opened the stream closes it`() {
        val connection = Connection(ByteArrayInputStream(list))
        channelsIn(connection)
        assertTrue(!connection.closed)
    }

    @Test
    fun `a connection lost after the reading costs the sum only`() {
        val connection = Connection(ByteArrayInputStream(list))
        val first = runBlocking {
            readSummed(connection, marks) { from -> from.read().also { connection.close() } }
        }
        assertEquals('#'.code, first)
        assertNull(marks.sum)
    }

    @Test
    fun `an address that never ends is let go`() {
        val endless = object : InputStream() {
            override fun read(): Int = 0
        }
        runBlocking { readSummed(endless, marks) { it.read() } }
        assertNull(marks.sum)
    }

    @Test
    fun `the copy is whole when the reader stops early and closes`() {
        val guide = "<tv><channel id=\"a\"/></tv>\n".repeat(2_000).toByteArray()
        val copy = ByteArrayOutputStream()
        runBlocking {
            GzipCacheStream(copy).use { out ->
                readSummed(Connection(ByteArrayInputStream(guide)), marks, copy = out) { from -> from.use { it.read(ByteArray(100)) } }
            }
        }
        assertEquals(sumOf(guide), marks.sum)
        assertEquals(guide.decodeToString(), GZIPInputStream(copy.toByteArray().inputStream()).readBytes().decodeToString())
    }
}
