package tv.own.owntv.core.sync

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.repository.GuideFetch

/** The daily refresh of a playlist whose file is the one read last time. */
class PlaylistFileTest {
    private val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
    private val url = "http://127.0.0.1:${server.localPort}/list.m3u"
    private val folder = Files.createTempDirectory("playlist").toFile()
    private val source = SourceEntity(id = 7, name = "TV", type = SourceType.M3U, url = url, createdAt = 1)
    private val notes = object : PlaylistNotes {
        val kept = HashMap<Long, String?>()
        override fun of(sourceId: Long) = kept[sourceId]
        override fun put(sourceId: Long, note: String?) {
            kept[sourceId] = note
        }
    }
    private var rows = 20
    private val playlist = PlaylistFile(GuideFetch(HttpClient(OkHttpClient())), notes, folder) { rows }

    @Volatile private var text = "#EXTM3U one"
    @Volatile private var cut = 0

    @Before
    fun setUp() {
        Thread {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: IOException) { break }
                socket.use {
                    val reader = it.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    val head = "HTTP/1.1 200 OK\r\nContent-Length: ${text.length + cut}\r\nConnection: close\r\n\r\n"
                    it.getOutputStream().write((head + text).toByteArray())
                }
            }
        }.apply { isDaemon = true }.start()
    }

    @After
    fun tearDown() {
        server.close()
        folder.deleteRecursively()
    }

    private fun changed(as_: SourceEntity = source, now: Long = 10) = runBlocking { playlist.changed(as_, url, emptyMap(), 1, now) }

    private fun readOnce() = runBlocking {
        val fresh = playlist.changed(source, url, emptyMap(), 1, 10)!!
        val read = playlist.read(source) { it.readBytes().decodeToString() }
        playlist.note(source, fresh.marks, 10)
        read
    }

    @Test
    fun `the same file is not read twice`() {
        assertEquals(text, readOnce())
        assertNull(changed())
        assertNull("its own date is no change", changed(source.copy(lastSyncAt = 99)))
        assertTrue("no file is left behind", folder.list().orEmpty().isEmpty())
    }

    @Test
    fun `another file is read`() {
        readOnce()
        text = "#EXTM3U two"
        assertNotNull(changed())
    }

    @Test
    fun `other settings other rows and old notes mean reading`() {
        readOnce()
        assertNotNull(changed(source.copy(cleanChannelNames = true)))
        assertNotNull(changed(now = 10 + PlaylistSeen.TRUST_MS))
        rows = 19
        assertNotNull(changed())
        rows = 20
        playlist.forget(source.id)
        assertNotNull(changed())
    }

    @Test
    fun `half a playlist is no playlist`() {
        cut = 100
        assertTrue(runCatching { changed() }.exceptionOrNull() is IOException)
        assertTrue(folder.list().orEmpty().isEmpty())
    }
}
