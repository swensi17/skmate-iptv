package tv.own.owntv.core.metadata

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketTimeoutException
import javax.net.SocketFactory

class TmdbPictureFallbackTest {
    private val tmdb = "https://image.tmdb.org/t/p/w185/aaaaaaaa1.jpg"
    private val ours = "https://nutrokstore.xyz/skmate/tmdb/w185/aaaaaaaa1.jpg"
    private val asked = mutableListOf<Request>()
    private var clock = 1_000L
    private var answer: (String) -> Pair<Int, String>? = { 200 to "image/jpeg" }

    private var saved = 0L
    private var spare = 0L
    private var marks = 0L
    private val client = OkHttpClient.Builder()
        .addInterceptor(
            TmdbPictureFallback(
                TmdbWay({ clock }, { saved }, { saved = it }), TmdbWay({ clock }, { spare }, { spare = it }, TmdbWay.SPARE_MS),
                TmdbWay({ clock }, { marks }, { marks = it }),
            ),
        )
        .addInterceptor { chain ->
            asked += chain.request()
            val (code, type) = answer(chain.request().url.host) ?: throw IOException("closed")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("-")
                .body("x".toResponseBody(type.toMediaType())).build()
        }.build()

    private fun get(url: String): Int = client
        .newCall(Request.Builder().url(url).header("X-Own", "1").build()).execute().use { it.code }

    private fun hosts() = asked.map { it.url.host }

    @Test
    fun `goes straight while TMDB answers`() {
        assertEquals(200, get(tmdb))
        assertEquals(listOf("image.tmdb.org"), hosts())
    }

    @Test
    fun `a closed picture comes from the server, first for a day, with none of the request's headers`() {
        answer = { host -> if (host == "image.tmdb.org") null else 200 to "image/jpeg" }
        assertEquals(200, get(tmdb))
        assertEquals(ours, asked.last().url.toString())
        assertNull(asked.last().header("X-Own"))
        asked.clear()
        get(tmdb)
        assertEquals(listOf("nutrokstore.xyz"), hosts())
        asked.clear()
        clock += 25 * 3_600_000L
        get(tmdb)
        assertEquals("image.tmdb.org", hosts().first())
    }

    @Test
    fun `a silent server gives way to TMDB, and its page is not a picture`() {
        answer = { host -> if (host == "image.tmdb.org") 403 to "text/html" else 200 to "image/jpeg" }
        get(tmdb)
        answer = { host -> if (host == "image.tmdb.org") 200 to "image/jpeg" else 200 to "text/html" }
        asked.clear()
        assertEquals(200, get(tmdb))
        assertEquals(listOf("nutrokstore.xyz", "image.tmdb.org"), hosts())
        answer = { null }
        assertThrows(IOException::class.java) { get(tmdb) }
    }

    @Test
    fun `where TMDB is closed the next start goes to the server at once`() {
        answer = { host -> if (host == "image.tmdb.org") null else 200 to "image/jpeg" }
        get(tmdb)
        val restarted = TmdbWay({ clock }, { saved })
        assertTrue(restarted.serverFirst)
        clock -= 30 * 24 * 3_600_000L
        assertFalse("a clock set back", restarted.serverFirst)
    }

    /** The block as viewers in Russia have it: the connection is taken and nothing ever comes. */
    @Test
    fun `an address that stays silent gives way in moments`() = silentServer { port ->
        val blocked = OkHttpClient.Builder()
            .addInterceptor(TmdbPictureFallback(waitMs = 300))
            .addInterceptor { chain ->
                if (chain.request().url.host == "image.tmdb.org") return@addInterceptor chain.proceed(chain.request())
                picture(chain.request(), "ours".toResponseBody("image/jpeg".toMediaType()))
            }
            .socketFactory(LocalSockets(port))
            .dns { listOf(InetAddress.getLoopbackAddress()) }
            .build()
        val started = System.nanoTime()
        blocked.newCall(Request.Builder().url(tmdb).build()).execute().use { assertEquals("ours", it.body.string()) }
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("$tookMs ms", tookMs < 5_000)
    }

    /** The other block: the first kilobytes come, then the line goes quiet. */
    @Test
    fun `half a picture is asked from the server`() {
        val halved = OkHttpClient.Builder()
            .addInterceptor(TmdbPictureFallback())
            .addInterceptor { chain ->
                val closed = chain.request().url.host == "image.tmdb.org"
                val type = "image/jpeg".toMediaType()
                picture(chain.request(), if (closed) HalfBody(type) else "whole".toResponseBody(type))
            }.build()
        val body = halved.newCall(Request.Builder().url(tmdb).build()).execute().use { it.body.string() }
        assertEquals("whole", body)
    }

    private fun picture(request: Request, body: ResponseBody): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("-").body(body).build()

    private class HalfBody(private val type: MediaType) : ResponseBody() {
        override fun contentLength() = -1L
        override fun contentType() = type
        override fun source(): BufferedSource = object : Source {
            private var given = false
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (given) throw SocketTimeoutException("timeout")
                given = true
                sink.writeUtf8("half")
                return 4
            }
            override fun timeout() = Timeout.NONE
            override fun close() = Unit
        }.buffer()
    }

    /** Every connection goes to the machine's own [port], whatever address was meant. */
    private class LocalSockets(private val port: Int) : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun connect(endpoint: SocketAddress?, timeout: Int) =
                super.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), timeout)
        }
        override fun createSocket(host: String?, port: Int) = createSocket()
        override fun createSocket(host: String?, port: Int, local: InetAddress?, localPort: Int) = createSocket()
        override fun createSocket(host: InetAddress?, port: Int) = createSocket()
        override fun createSocket(host: InetAddress?, port: Int, local: InetAddress?, localPort: Int) = createSocket()
    }

    private fun silentServer(block: (Int) -> Unit) = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { block(it.localPort) }

    @Test
    fun `other addresses pass untouched`() {
        answer = { 404 to "text/html" }
        assertEquals(404, get("https://provider.tv/t/p/w185/aaaaaaaa1.jpg"))
        assertEquals(1, asked.size)
        assertEquals(
            "https://nutrokstore.xyz/skmate/tmdb/w500/aaaaaaaa1.jpg",
            TmdbPictureFallback.serverPicture("https://image.tmdb.org/t/p/w600_and_h900_bestv2/aaaaaaaa1.jpg".toHttpUrl()).toString(),
        )
    }

    @Test
    fun `where the server is closed too the copy serves, in its one size, and goes first from then on`() {
        answer = { host -> if (host == "skmate.uz") 200 to "image/jpeg" else null }
        assertEquals(200, get(tmdb))
        assertEquals(listOf("image.tmdb.org", "nutrokstore.xyz", "skmate.uz"), hosts())
        assertEquals("https://skmate.uz/zal/p/w342/aaaaaaaa1.jpg", asked.last().url.toString())
        asked.clear()
        get(tmdb)
        assertEquals(listOf("skmate.uz"), hosts())
        // The copy without this picture: the others in their own order.
        answer = { host -> if (host == "nutrokstore.xyz") 200 to "image/jpeg" else 404 to "text/html" }
        asked.clear()
        assertEquals(200, get(tmdb))
        assertEquals(listOf("skmate.uz", "image.tmdb.org", "nutrokstore.xyz"), hosts())
        asked.clear()
        get(tmdb)
        assertEquals(listOf("nutrokstore.xyz"), hosts())
    }

    @Test
    fun `after a break of the network the small copies are asked for an hour, not for a day`() {
        answer = { host -> if (host == "skmate.uz") 200 to "image/jpeg" else null }
        get(tmdb)
        answer = { 200 to "image/jpeg" }
        clock += 3_600_000L - 1
        asked.clear()
        get(tmdb)
        assertEquals(listOf("skmate.uz"), hosts())
        clock += 1
        asked.clear()
        get(tmdb)
        assertEquals(listOf("image.tmdb.org"), hosts())
    }

    @Test
    fun `a studio's mark comes from the copy, and says nothing of the posters`() {
        val mark = "https://nutrokstore.xyz/skmate/tv/logo/kn-a.png"
        assertEquals(200, get(mark))
        assertEquals(listOf("nutrokstore.xyz"), hosts())
        answer = { host -> if (host == "nutrokstore.xyz") 200 to "text/html" else 200 to "image/png" }
        asked.clear()
        assertEquals(200, get(mark))
        assertEquals("https://skmate.uz/zal/logo/kn-a.png", asked.last().url.toString())
        asked.clear()
        get(mark)
        get(tmdb)
        assertEquals(listOf("skmate.uz", "image.tmdb.org"), hosts())
        answer = { null }
        assertThrows(IOException::class.java) { get(mark) }
        assertNull(TmdbPictureFallback.spareMark("https://nutrokstore.xyz/skmate/tv/logo/other.png".toHttpUrl()))
    }
}
