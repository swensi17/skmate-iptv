package tv.own.owntv.core.sync

import android.app.Application
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.BufferedReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType

/** A panel with two channels, two films and two shows in one group each, that may hang up instead of answering. */
private class Panel {
    private val socket = ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress())
    val url = "http://127.0.0.1:${socket.localPort}"

    /** How many times more it hangs up on an action, with the request read and nothing said. */
    val drops = ConcurrentHashMap<String, Int>()

    /** Answers other than the usual ones. */
    val answers = ConcurrentHashMap<String, String>()
    val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** It answers and closes, and does not say that it will. */
    @Volatile var closesSilently = false

    fun start() = Thread {
        while (!socket.isClosed) runCatching { socket.accept() }.onSuccess(::serve)
    }.apply { isDaemon = true }.start()

    fun stop() = socket.close()

    private fun serve(client: Socket) = Thread {
        runCatching {
            client.use {
                val reader = it.getInputStream().bufferedReader()
                while (answer(it, reader)) Unit
            }
        }
    }.apply { isDaemon = true }.start()

    private fun answer(client: Socket, reader: BufferedReader): Boolean {
        val line = reader.readLine().orEmpty()
        while (!reader.readLine().isNullOrEmpty()) Unit
        if (line.isEmpty()) return false
        val action = Regex("action=(\\w+)").find(line)?.groupValues?.get(1).orEmpty()
        asked += action
        val left = drops[action] ?: 0
        drops[action] = left - 1
        if (left <= 0) say(client, action)
        return left <= 0 && !closesSilently
    }

    private fun say(client: Socket, action: String) {
        val body = answers[action] ?: usual(action)
        val head = "HTTP/1.1 200 OK\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n"
        client.getOutputStream().write((head + body).toByteArray())
    }

    private fun usual(action: String) = when (action) {
        "get_live_streams" -> list { """{"stream_id":$it,"name":"Channel $it","category_id":"1"}""" }
        "get_vod_streams" -> list { """{"stream_id":$it,"name":"Film $it","category_id":"1"}""" }
        "get_series" -> list { """{"series_id":$it,"name":"Show $it","category_id":"1"}""" }
        "" -> """{"user_info":{"auth":1,"status":"Active","max_connections":"1"},"server_info":{}}"""
        else -> """[{"category_id":"1","category_name":"Group"}]"""
    }

    private fun list(item: (Int) -> String) = (1..2).joinToString(",", "[", "]", transform = item)

    private companion object {
        const val BACKLOG = 16
    }
}

/** A dropped connection was taken for an empty section: the import ended well with no channels. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class XtreamDropTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val panel = Panel()
    private val db = Room.inMemoryDatabaseBuilder(context, OwnTVDatabase::class.java).allowMainThreadQueries().build()
    private val sync = syncManager(context, db)

    @Before
    fun setUp() {
        panel.start()
        add()
    }

    @After
    fun tearDown() {
        panel.stop()
        db.close()
    }

    private fun add() = runBlocking {
        db.sourceDao().insert(
            SourceEntity(
                id = LIST, name = "TV", type = SourceType.XTREAM, url = panel.url, username = "user", password = "pass",
                createdAt = 1, maxConnections = 1,
            ),
        )
    }

    private fun read(asked: SyncContentTypes = SyncContentTypes()): SyncResult = runBlocking {
        sync.sync(db.sourceDao().getById(LIST)!!, onProgress = {}, contentTypes = asked).first
    }

    private fun stored() = runBlocking {
        listOf(
            db.channelDao().countForSourceOnce(LIST),
            db.movieDao().countForSourceOnce(LIST),
            db.seriesDao().countForSourceOnce(LIST),
        )
    }

    private fun assertClean(what: String, result: SyncResult) {
        assertTrue("$what $result", result is SyncResult.Success)
        assertEquals(what, emptyList<SyncWarning>(), (result as SyncResult.Success).warnings)
        assertEquals(what, listOf(2, 2, 2), stored())
    }

    private fun lost(result: SyncResult) = (result as SyncResult.Success).warnings.notLoaded()

    @Test
    fun `hung up on once or twice every section is read on a new connection`() {
        for (times in 1..2) {
            for (action in LISTS) {
                val what = "$action hung up on $times times"
                panel.asked.clear()
                panel.drops[action] = times
                assertClean("$what at first or on a refresh", read())
                assertEquals(what, times + 1, panel.asked.count { it == action })
            }
        }
    }

    @Test
    fun `hung up on three times a section comes group by group`() {
        LISTS.forEach { panel.drops[it] = 3 }
        assertTrue(read() is SyncResult.Success)
        assertEquals(listOf(2, 2, 2), stored())
    }

    @Test
    fun `a new playlist says which section did not load and it can be asked for again`() {
        panel.drops["get_live_streams"] = ALWAYS
        panel.drops["get_series"] = ALWAYS
        assertEquals(SyncContentTypes(live = true, movies = false, series = true), lost(read()))
        assertEquals(listOf(0, 2, 0), stored())
        assertTrue("no flood: ${panel.asked}", panel.asked.count { it == "get_live_streams" } <= 6)
        panel.drops.clear()
        assertClean("once more", read(SyncContentTypes(live = true, movies = false, series = true)))
    }

    @Test
    fun `a new playlist of which nothing came is not added as an empty one`() {
        LISTS.forEach { panel.drops[it] = ALWAYS }
        assertTrue(read() is SyncResult.Failed)
    }

    @Test
    fun `a refresh hung up on leaves what is stored`() {
        assertClean("at first", read())
        panel.drops["get_vod_streams"] = ALWAYS
        panel.drops["get_series"] = ALWAYS
        assertEquals(SyncContentTypes(live = false, movies = true, series = true), lost(read()))
        assertEquals(listOf(2, 2, 2), stored())
        panel.drops.clear()
        panel.drops["get_live_streams"] = ALWAYS
        assertTrue("without its channels it is not refreshed", read() is SyncResult.Failed)
        assertEquals(listOf(2, 2, 2), stored())
    }

    @Test
    fun `groups that did not come are no empty section either`() {
        listOf("get_live_categories", "get_vod_categories", "get_series_categories").forEach { panel.drops[it] = 2 }
        assertClean("the third time", read())
        panel.drops["get_vod_categories"] = ALWAYS
        assertEquals(SyncContentTypes(live = false, movies = true, series = false), lost(read()))
        assertEquals(listOf(2, 2, 2), stored())
    }

    @Test
    fun `a server that closes without a word is read whole`() {
        panel.closesSilently = true
        assertClean("at first", read())
        assertClean("on a refresh", read())
    }

    @Test
    fun `an empty section is empty`() {
        for (action in listOf("get_vod_streams", "get_vod_categories", "get_series", "get_series_categories")) {
            panel.answers[action] = "[]"
        }
        val result = read()
        assertTrue("$result", result is SyncResult.Success)
        assertEquals(emptyList<SyncWarning>(), (result as SyncResult.Success).warnings)
        assertEquals(listOf(2, 0, 0), stored())
    }

    private companion object {
        const val LIST = 7L
        const val ALWAYS = 1_000
        val LISTS = listOf("get_live_streams", "get_vod_streams", "get_series")
    }
}

/** The code before knew no such thing. */
private fun List<SyncWarning>.notLoaded() = SyncContentTypes(live = false, movies = false, series = false)
