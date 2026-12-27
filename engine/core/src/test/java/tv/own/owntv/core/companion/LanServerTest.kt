package tv.own.owntv.core.companion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** The page's server over real sockets, spoken to the way a phone and an ill-wisher would. */
class LanServerTest {
    private val got = CopyOnWriteArrayList<LanMail>()
    private val locked = AtomicInteger()
    private var server = LanServer()
    private lateinit var open: LanServer.Opened

    @After
    fun down() = server.close()

    private fun up(window: LanWindow = form(), port: Int = 0) {
        open = server.open("127.0.0.1", port, window)
    }

    private fun form(files: Boolean = false, says: String? = null) = LanWindow(
        page = { "<!doctype html>page" },
        receive = {
            if (says == null) got += it
            says
        },
        takesFiles = files,
        onPinLocked = { locked.incrementAndGet() },
    )

    private class Answer(val status: Int, val head: String, val body: ByteArray) {
        val json get() = JSONObject(String(body))
    }

    private fun ask(
        method: String,
        path: String,
        body: ByteArray = ByteArray(0),
        headers: Map<String, String> = emptyMap(),
        host: String = "127.0.0.1:${open.port}",
    ): Answer = Socket("127.0.0.1", open.port).use { socket ->
        socket.soTimeout = 5_000
        val head = StringBuilder("$method $path HTTP/1.1\r\nHost: $host\r\nContent-Length: ${body.size}\r\n")
        headers.forEach { (name, value) -> head.append("$name: $value\r\n") }
        socket.getOutputStream().apply {
            write(head.append("\r\n").toString().toByteArray())
            write(body)
            flush()
        }
        val all = socket.getInputStream().readBytes()
        val split = String(all, Charsets.ISO_8859_1).indexOf("\r\n\r\n")
        val top = String(all, 0, split)
        Answer(top.split(' ')[1].toInt(), top, all.copyOfRange(split + 4, all.size))
    }

    private fun send(key: String, sealed: String, headers: Map<String, String> = emptyMap(), host: String = "127.0.0.1:${open.port}") =
        ask("POST", "/send", sealed.toByteArray(), mapOf("Content-Type" to "application/json", "X-Skmate-Key" to LanSeal.id(key)) + headers, host)

    private fun playlist(key: String = open.key) = LanSeal.box(key, LanSeal.SEND, """{"kind":"m3u","url":"http://tv.example/a.m3u","name":"Дом"}""")

    private fun pin(digits: String) = ask("POST", "/pin", JSONObject().put("pin", digits).toString().toByteArray())

    private fun wrongPin(n: Int) = ((open.pin.toInt() + 1 + n) % 1_000_000).toString().padStart(6, '0')

    private fun isOpen(): Boolean = try {
        Socket("127.0.0.1", open.port).close()
        true
    } catch (_: IOException) {
        false
    }

    @Test
    fun `gives the page and says who it is`() {
        up()
        val page = ask("GET", "/")
        assertEquals(200, page.status)
        assertEquals("<!doctype html>page", String(page.body))
        assertTrue(page.head.contains("Cache-Control: no-store"))
        assertTrue(page.head.contains("Content-Security-Policy: default-src 'none'"))
        val ping = ask("GET", "/ping").json
        assertEquals("skmate", ping.getString("app"))
        assertEquals(1, ping.getInt("v"))
        assertEquals(404, ask("GET", "/etc/passwd").status)
        assertEquals(404, ask("GET", "/../databases/owntv").status)
        assertEquals(404, ask("GET", "/send").status)
        assertEquals(404, ask("POST", "/take").status)
    }

    @Test
    fun `takes one playlist and no second one`() {
        up()
        val sealed = playlist()
        assertEquals(200, send(open.key, sealed).status)
        assertEquals("Дом", got.single().fields.getString("name"))
        assertEquals(410, send(open.key, sealed).status)
        assertEquals(410, send(open.key, playlist()).status)
        assertEquals(1, got.size)
    }

    @Test
    fun `what the form has wrong is said and may be sent again`() {
        up(form(says = "no address"))
        val answer = send(open.key, playlist())
        assertEquals(400, answer.status)
        assertEquals("no address", answer.json.getString("error"))
        assertEquals(400, send(open.key, playlist()).status)
    }

    @Test
    fun `a foreign key opens nothing`() {
        up()
        val other = LanSeal.newKey()
        assertEquals(403, send(other, playlist(other)).status)
        assertEquals(403, send(open.key, playlist(other)).status)
        assertEquals(403, ask("POST", "/send", playlist().toByteArray()).status)
        // The key itself in place of its name is no better than nothing.
        assertEquals(403, ask("POST", "/send", playlist().toByteArray(), mapOf("X-Skmate-Key" to open.key)).status)
        assertTrue(got.isEmpty())
        assertEquals(200, send(open.key, playlist()).status)
    }

    @Test
    fun `another host or site is refused`() {
        up()
        for (host in listOf("evil.example", "evil.example:${open.port}", "127.0.0.1", "localhost:${open.port}")) {
            assertEquals(host, 403, ask("GET", "/", host = host).status)
            assertEquals(host, 403, send(open.key, playlist(), host = host).status)
        }
        for (origin in listOf("https://evil.example", "null", "http://127.0.0.1")) {
            assertEquals(origin, 403, send(open.key, playlist(), mapOf("Origin" to origin)).status)
        }
        assertTrue(got.isEmpty())
        assertEquals(200, send(open.key, playlist(), mapOf("Origin" to "http://127.0.0.1:${open.port}")).status)
    }

    @Test
    fun `a large request is refused before it is read`() {
        up()
        val big = ByteArray(LanServer.FORM_BODY + 1) { 'a'.code.toByte() }
        assertEquals(413, ask("POST", "/send", big, mapOf("X-Skmate-Key" to LanSeal.id(open.key))).status)
        val named = mapOf("X-Skmate-Key" to LanSeal.id(open.key), "Content-Type" to "application/octet-stream")
        assertEquals("this window takes no files", 400, ask("POST", "/send", ByteArray(100), named).status)
        assertEquals(413, ask("POST", "/pin", ByteArray(1_000)).status)
        assertEquals(200, send(open.key, playlist()).status)
    }

    @Test
    fun `the digits open the page with a key of their own`() {
        up()
        assertEquals(403, pin(wrongPin(0)).status)
        val answer = pin(open.pin)
        assertEquals(200, answer.status)
        val key = answer.json.getString("key")
        assertNotEquals(open.key, key)
        assertEquals(200, send(key, playlist(key)).status)
    }

    @Test
    fun `five wrong guesses close the digits and leave the key`() {
        up()
        repeat(LanServer.PIN_TRIES - 1) { assertEquals(403, pin(wrongPin(it)).status) }
        assertEquals(429, pin(wrongPin(9)).status)
        assertEquals("the right digits come too late", 429, pin(open.pin).status)
        assertEquals(1, locked.get())
        assertEquals(200, send(open.key, playlist()).status)
    }

    @Test
    fun `takes a file`() {
        up(form(files = true))
        val file = ByteArray(2_000_000) { (it * 7).toByte() }
        val body = LanSeal.closeFile(open.key, LanSeal.SEND, JSONObject().put("kind", "backup"), file)
        val named = mapOf("X-Skmate-Key" to LanSeal.id(open.key), "Content-Type" to "application/octet-stream")
        assertEquals(200, ask("POST", "/send", body, named).status)
        assertArrayEquals(file, got.single().file!!.bytes())
        assertEquals("backup", got.single().fields.getString("kind"))
    }

    @Test
    fun `gives a file away only to the key`() {
        val file = "a backup".toByteArray()
        up(LanWindow(page = { "" }, give = { "a.own" to file }))
        assertEquals(403, ask("POST", "/take").status)
        assertEquals(404, send(open.key, playlist()).status)
        val taken = ask("POST", "/take", headers = mapOf("X-Skmate-Key" to LanSeal.id(open.key)))
        assertEquals(200, taken.status)
        assertFalse(String(taken.body, Charsets.ISO_8859_1).contains("a backup"))
        assertArrayEquals(file, LanSeal.openFile(open.key, LanSeal.TAKE, taken.body)!!.file!!.bytes())
    }

    @Test
    fun `the port closes with the window and after its time`() {
        up()
        assertTrue(isOpen())
        server.close()
        // Java lets the port go once the thread waiting on it has woken up, a moment after close().
        if (isOpen()) Thread.sleep(200)
        assertFalse(isOpen())

        server = LanServer(lifeMs = 300)
        up()
        assertTrue(isOpen())
        Thread.sleep(500)
        // One more knock may still be let in; it hears that the window is over.
        if (isOpen()) Thread.sleep(200)
        assertFalse(isOpen())
    }

    @Test
    fun `a new window has a new key and new digits work only there`() {
        up()
        val old = open
        up()
        assertNotEquals(old.key, open.key)
        assertEquals(403, send(old.key, playlist(old.key)).status)
    }

    @Test
    fun `a taken port is passed by`() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { other ->
            up(port = other.localPort)
            assertNotEquals(other.localPort, open.port)
            assertEquals(200, ask("GET", "/ping").status)
        }
    }

    @Test
    fun `garbage does not bring it down`() {
        up()
        for (junk in listOf("\r\n\r\n", "GET\r\n\r\n", "x".repeat(20_000), "GET / HTTP/1.1\r\nHost: a\r\nHost: b\r\n\r\n")) {
            Socket("127.0.0.1", open.port).use { socket ->
                socket.getOutputStream().write(junk.toByteArray())
                socket.shutdownOutput()
                socket.soTimeout = 5_000
                runCatching { socket.getInputStream().readBytes() }
            }
        }
        assertEquals(200, ask("GET", "/ping").status)
    }
}
