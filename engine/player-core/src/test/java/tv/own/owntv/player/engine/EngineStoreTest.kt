package tv.own.owntv.player.engine

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class EngineStoreTest {
    @get:Rule val folder = TemporaryFolder()

    // As a library, what is packed is smaller than what comes out.
    private fun code(seed: Int, size: Int) = Random(seed).let { r -> ByteArray(size) { r.nextInt(16).toByte() } }
    private val first = code(1, 300_000)
    private val second = code(2, 5_000)
    private val asked = ArrayList<String>()
    private lateinit var root: File

    @Before fun root() { root = File(folder.root, "engine") }

    private fun sum(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun lib(name: String, b: ByteArray) = EngineLib(name, b.size.toLong(), sum(b))
    private val pack = EnginePack("vlc", "2", "arm64-v8a", listOf(lib("a.so", first), lib("b.so", second)))

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()
    private val good = zip("a.so" to first, "b.so" to second)

    private fun answer(q: Request, code: Int, body: ByteArray, vararg headers: Pair<String, String>) = Response.Builder()
        .request(q).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody())
        .apply { headers.forEach { (k, v) -> header(k, v) } }.build()

    /** A server that goes on from where it is asked. */
    private fun serve(q: Request, file: ByteArray): Response {
        val from = q.header("Range")?.substringAfter('=')?.substringBefore('-')?.toInt() ?: return answer(q, 200, file)
        if (from >= file.size) return answer(q, 416, ByteArray(0))
        return answer(q, 206, file.copyOfRange(from, file.size), "Content-Range" to "bytes $from-${file.size - 1}/${file.size}")
    }

    private fun store(space: Long = Long.MAX_VALUE / 4, server: (Request) -> Response) = EngineStore(
        root, pack,
        { client(server) },
    ) { space }

    private fun client(server: (Request) -> Response) =
        OkHttpClient.Builder().addInterceptor { chain ->
            asked += chain.request().url.host + " " + chain.request().header("Range").orEmpty()
            server(chain.request())
        }.build()

    private fun EngineStore.get(vararg hosts: String = arrayOf("one"), pace: (Int) -> Boolean = { true }) =
        fetch(hosts.map { "http://$it/" }, {}, pace)

    @Test fun `it is put in place whole and read-only`() {
        val s = store { serve(it, good) }
        assertFalse(s.installed())
        assertEquals(EngineStore.Outcome.READY, s.get())
        assertTrue(s.installed())
        assertTrue(first.contentEquals(s.file(pack.libs[0]).readBytes()))
        assertFalse(s.file(pack.libs[0]).canWrite())
        assertEquals(listOf(pack.id), root.list()!!.toList())
    }

    @Test fun `a broken download goes on from where it stopped`() {
        val s = store { serve(it, good) }
        assertEquals(EngineStore.Outcome.STOPPED, s.get(pace = { false }))
        assertFalse(s.installed())
        val kept = File(root, "${pack.id}.part").length()
        assertTrue(kept > 0)
        assertEquals(EngineStore.Outcome.READY, s.get())
        assertEquals("one bytes=$kept-", asked.last())
    }

    @Test fun `a server that cannot go on sends it from the start`() {
        val s = store { answer(it, 200, good) }
        s.get(pace = { false })
        assertEquals(EngineStore.Outcome.READY, s.get())
    }

    @Test fun `one that had come whole is only unpacked`() {
        root.mkdirs()
        File(root, "${pack.id}.part").writeBytes(good)
        assertEquals(EngineStore.Outcome.READY, store { serve(it, good) }.get())
    }

    @Test fun `the second address is asked when the first has nothing`() {
        assertEquals(EngineStore.Outcome.READY, store { if (it.url.host == "one") answer(it, 404, ByteArray(0)) else serve(it, good) }.get("one", "two"))
    }

    @Test fun `a file with another sum is never put in place`() {
        val bad = first.copyOf().also { it[7]++ }
        for (wrong in listOf(zip("a.so" to bad, "b.so" to second), zip("a.so" to first), zip("../a.so" to first), "<html>".toByteArray(), good.copyOf(good.size / 2))) {
            val s = store { serve(it, wrong) }
            assertEquals(EngineStore.Outcome.FAILED, s.get())
            assertFalse(s.installed())
            assertEquals("nothing is left to go on from", emptyList<String>(), root.list()!!.toList())
        }
        assertEquals(EngineStore.Outcome.READY, store { serve(it, good) }.get())
    }

    @Test fun `without room nothing is asked for`() {
        assertEquals(EngineStore.Outcome.NO_SPACE, store(space = 10_000_000) { serve(it, good) }.get())
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `room gone on the way leaves nothing behind`() {
        var room = Long.MAX_VALUE / 4
        var gone = false
        val s = EngineStore(root, pack, { client { q -> if (gone) { room = 1_000_000; answer(q, 500, ByteArray(0)) } else serve(q, good) } }) { room }
        s.get(pace = { false })
        gone = true
        assertEquals(EngineStore.Outcome.NO_SPACE, s.get("one", "two"))
        assertEquals(2, asked.size)
        assertTrue(root.listFiles().orEmpty().isEmpty())
    }

    @Test fun `other versions go, this one stays`() {
        val s = store { serve(it, good) }
        s.get()
        File(root, "vlc-1-arm64-v8a").mkdirs(); File(root, "vlc-1-arm64-v8a.part").writeText("x"); File(root, "mpv-1").mkdirs()
        s.tidy()
        assertEquals(setOf(pack.id, "mpv-1"), root.list()!!.toSet())
        assertTrue(s.installed())
    }
}
