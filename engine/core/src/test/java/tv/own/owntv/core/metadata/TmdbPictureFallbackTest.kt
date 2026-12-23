package tv.own.owntv.core.metadata

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class TmdbPictureFallbackTest {
    private val tmdb = "https://image.tmdb.org/t/p/w185/aaaaaaaa1.jpg"
    private val ours = "https://nutrokstore.xyz/skmate/tmdb/w185/aaaaaaaa1.jpg"
    private val asked = mutableListOf<Request>()
    private var clock = 1_000L
    private var answer: (String) -> Pair<Int, String>? = { 200 to "image/jpeg" }

    private val client = OkHttpClient.Builder()
        .addInterceptor(TmdbPictureFallback { clock })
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
    fun `other addresses pass untouched`() {
        answer = { 404 to "text/html" }
        assertEquals(404, get("https://provider.tv/t/p/w185/aaaaaaaa1.jpg"))
        assertEquals(1, asked.size)
        assertEquals(
            "https://nutrokstore.xyz/skmate/tmdb/w500/aaaaaaaa1.jpg",
            TmdbPictureFallback.serverPicture("https://image.tmdb.org/t/p/w600_and_h900_bestv2/aaaaaaaa1.jpg".toHttpUrl()).toString(),
        )
    }
}
