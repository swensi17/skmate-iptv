package tv.own.owntv.core.repository

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.epg.GuideSeen
import tv.own.owntv.core.network.HttpClient

class GuideFetchTest {
    private val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
    private val url = "http://127.0.0.1:${server.localPort}/guide.xml"
    private val file = File.createTempFile("guide", ".tmp")
    private val fetch = GuideFetch(HttpClient(OkHttpClient()))

    @Volatile private var guide = "<tv>one</tv>"
    @Volatile private var etag: String? = null
    @Volatile private var cutShort = false

    @Before
    fun setUp() {
        Thread {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: IOException) { break }
                answer(socket)
            }
        }.apply { isDaemon = true }.start()
    }

    @After
    fun tearDown() {
        server.close()
        file.delete()
    }

    private fun answer(socket: Socket) = socket.use {
        val reader = it.getInputStream().bufferedReader()
        val asked = generateSequence { reader.readLine() }.takeWhile(String::isNotEmpty).toList()
        val mark = etag
        val same = mark != null && asked.any { line -> line.equals("If-None-Match: $mark", ignoreCase = true) }
        val length = if (cutShort) guide.length + 100 else guide.length
        val head = if (same) "HTTP/1.1 304 Not Modified\r\n" else "HTTP/1.1 200 OK\r\nContent-Length: $length\r\n"
        val tag = mark?.let { "ETag: $it\r\n" }.orEmpty()
        it.getOutputStream().write("$head${tag}Connection: close\r\n\r\n${if (same) "" else guide}".toByteArray())
    }

    private fun download(seen: GuideSeen? = null) = runBlocking { fetch.download(url, null, 1, seen, file) }

    private fun noteOf(got: FetchedGuide) =
        GuideSeen("wants", got.marks.etag, got.marks.lastModified, got.marks.sum.orEmpty(), 0, 0, 0, 0)

    private fun stored() = GZIPInputStream(file.inputStream()).use { it.readBytes().decodeToString() }

    @Test
    fun `the first download is a new file`() {
        val got = download()
        assertTrue(got is FetchedGuide.Fresh)
        assertNotNull(got.marks.sum)
        assertEquals(guide, stored())
    }

    @Test
    fun `the server says the file is the same`() {
        etag = "\"1\""
        val note = noteOf(download())
        assertEquals("\"1\"", note.etag)
        assertTrue(download(note) is FetchedGuide.Same)
        assertFalse("nothing was downloaded", file.exists())
    }

    @Test
    fun `without marks the same bytes are the same file`() {
        val note = noteOf(download())
        assertTrue(download(note) is FetchedGuide.Same)
        assertEquals("kept for the channels matched later", guide, stored())
    }

    @Test
    fun `other bytes are a new file`() {
        val note = noteOf(download())
        guide = "<tv>two</tv>"
        assertTrue(download(note) is FetchedGuide.Fresh)
        assertEquals(guide, stored())
    }

    @Test
    fun `half a file is never taken for the whole one`() {
        cutShort = true
        val got = download()
        assertNotNull((got as FetchedGuide.Fresh).broke)
        assertNull(got.marks.sum)
        assertEquals("what came is still there to read", guide, stored())
    }
}
