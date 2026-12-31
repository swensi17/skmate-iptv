package tv.own.owntv.core.sync

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType

/** A small server with one playlist. */
private class ListServer {
    private val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
    val url = "http://127.0.0.1:${socket.localPort}/list.m3u"

    @Volatile var body = ByteArray(0)

    @Volatile var headers = ""

    /** How many bytes are promised and never sent. */
    @Volatile var missing = 0

    /** How many times it says it is busy first. */
    @Volatile var refusals = 0

    fun start() = Thread {
        while (!socket.isClosed) runCatching { answer(socket.accept()) }
    }.apply { isDaemon = true }.start()

    fun stop() = socket.close()

    private fun answer(asked: Socket) = asked.use {
        val reader = it.getInputStream().bufferedReader()
        while (!reader.readLine().isNullOrEmpty()) Unit
        val status = if (refusals-- > 0) "503 Busy" else "200 OK"
        val size = "Content-Length: ${body.size + missing}"
        val head = "HTTP/1.1 $status\r\n$headers$size\r\nConnection: close\r\n\r\n"
        it.getOutputStream().write(head.toByteArray() + body)
    }
}

/** A playlist added by its link and refreshed by the button: a real server, a real database. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlaylistImportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = ListServer()
    private val db = Room.inMemoryDatabaseBuilder(context, OwnTVDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val sync = syncManager(context, db)

    @Before
    fun setUp() {
        server.body = list("One", "Two", "Three")
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
        db.close()
    }

    private fun list(vararg names: String) = names.joinToString("", "#EXTM3U\n") {
        "#EXTINF:-1 group-title=\"Group\",$it\nhttp://example.test/live/$it.ts\n"
    }.toByteArray()

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun add(url: String = server.url) = runBlocking {
        db.sourceDao().insert(
            SourceEntity(id = LIST, name = "TV", type = SourceType.M3U, url = url, createdAt = 1, maxConnections = 1),
        )
    }

    /** What the import and the refresh button run; nothing here is an automatic refresh. */
    private fun read(): SyncResult = runBlocking {
        sync.sync(db.sourceDao().getById(LIST)!!, onProgress = {}).first
    }

    private fun stored() = runBlocking { db.channelDao().countForSourceOnce(LIST) }

    private fun note() =
        context.getSharedPreferences("playlist_seen", Context.MODE_PRIVATE).getString("$LIST", null)

    private fun assertRead(channels: Int) {
        val result = read()
        assertTrue("$result", result is SyncResult.Success)
        assertEquals(channels, stored())
    }

    private fun assertRefused(channels: Int) {
        val result = read()
        assertTrue("$result", result is SyncResult.Failed)
        assertEquals("what is stored stays", channels, stored())
    }

    @Test
    fun `a playlist is added and refreshed by hand`() {
        add()
        assertRead(channels = 3)
        assertNotNull("the next automatic refresh can compare", note())
        assertRead(channels = 3)
        server.body = list("One", "Two", "Three", "Four")
        assertRead(channels = 4)
    }

    @Test
    fun `a playlist the server packs is added and refreshed by hand`() {
        server.headers = "Content-Encoding: gzip\r\n"
        server.body = gzip(server.body)
        add()
        repeat(2) { assertRead(channels = 3) }
        assertNotNull(note())
    }

    @Test
    fun `a gzipped file is added and refreshed by hand`() {
        server.body = gzip(server.body)
        add()
        repeat(2) { assertRead(channels = 3) }
        assertNotNull(note())
    }

    @Test
    fun `a server busy at first is asked again`() {
        server.refusals = 1
        add()
        assertRead(channels = 3)
    }

    @Test
    fun `an empty answer a page and half a file leave the channels`() {
        add()
        assertRead(channels = 3)
        val whole = server.body
        for (bad in listOf(ByteArray(0), "<html>Sign in</html>".toByteArray(), gzip(whole).copyOf(HALF))) {
            server.body = bad
            assertRefused(channels = 3)
        }
        server.body = whole
        server.missing = HALF
        assertRefused(channels = 3)
        server.missing = 0
        assertRead(channels = 3)
    }

    @Test
    fun `a file from the device is added and refreshed`() {
        val file = File.createTempFile("list", ".m3u")
        try {
            file.writeBytes(server.body)
            add(file.absolutePath)
            repeat(2) { assertRead(channels = 3) }
        } finally {
            file.delete()
        }
    }

    private companion object {
        const val LIST = 7L
        const val HALF = 20
    }
}
