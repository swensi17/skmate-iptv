package tv.own.owntv.features.drm

import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val DAY = 24 * 60 * 60_000L

class DrmSiteTest {
    @get:Rule val folder = TemporaryFolder()

    private val ours = pair()
    private val key = ours.public.encoded.toByteString().base64()
    private val script = "the page".toByteArray()
    private val site = HashMap<String, ByteArray>()
    private val asked = ArrayList<String>()
    private var now = 1_800_000_000_000L

    private fun pair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun signed(
        page: Int,
        by: KeyPair = ours,
        min: Int = 1,
        max: Int = 1,
        what: String = "lite-android",
    ): String {
        val js = JSONObject().put("size", script.size).put("sha256", script.toByteString().sha256().hex())
        val payload = JSONObject().put("what", what).put("page", page)
            .put("bridge", JSONObject().put("min", min).put("max", max))
            .put("files", JSONObject().put("drm.js", js)).toString()
        val sig = Signature.getInstance("SHA256withECDSA").apply { initSign(by.private); update(payload.toByteArray()) }
        return JSONObject().put("payload", payload).put("sig", sig.sign().toByteString().base64()).toString()
    }

    private fun publish(page: Int, text: String = signed(page), js: ByteArray = script) {
        site["page.json"] = text.toByteArray()
        site["$page/drm.js"] = js
    }

    private fun store() = DrmStore(File(folder.root, "lite"))

    private fun look(store: DrmStore): Int? {
        now += DAY
        return DrmUpdate(store, key) { name, max ->
            asked += name
            site[name]?.takeIf { it.size <= max }
        }.look(now)
    }

    @Test fun `the page in the app has the number and the bridge the code goes by`() {
        val own = JSONObject(File("src/main/assets/drm/page.json").readText())
        assertEquals(DRM_PAGE, own.getInt("page"))
        assertEquals(DRM_BRIDGE, own.getInt("bridge"))
    }

    @Test fun `a newer page is kept and opened from then on`() {
        publish(DRM_PAGE + 1)
        val store = store()
        assertNull(store.choose())
        assertEquals(DRM_PAGE + 1, look(store))
        val later = store()
        val r = later.choose()!!
        assertEquals(DRM_PAGE + 1, r.page)
        assertArrayEquals(script, later.script(r))
    }

    @Test fun `a signature that is not ours or a text changed after it is refused before any file`() {
        publish(DRM_PAGE + 1, signed(DRM_PAGE + 1, by = pair()))
        assertNull(look(store()))
        val raised = "\\\"page\\\":${DRM_PAGE + 2}"
        publish(DRM_PAGE + 1, signed(DRM_PAGE + 1).replace("\\\"page\\\":${DRM_PAGE + 1}", raised))
        assertNull(look(store()))
        publish(DRM_PAGE + 1, signed(DRM_PAGE + 1, what = "tv"))
        assertNull(look(store()))
        publish(DRM_PAGE + 1, "<html>not found</html>")
        assertNull(look(store()))
        assertEquals(setOf("page.json"), asked.toSet())
        assertNull(store().choose())
    }

    @Test fun `a damaged or cut file is not kept`() {
        publish(DRM_PAGE + 1, js = "the pagE".toByteArray())
        assertNull(look(store()))
        publish(DRM_PAGE + 1, js = "the".toByteArray())
        assertNull(look(store()))
        assertNull(store().choose())
    }

    @Test fun `without room on the TV the page before stays`() {
        publish(DRM_PAGE + 1)
        assertEquals(DRM_PAGE + 1, look(store()))
        // Nothing can be written where the next page goes, as on a full TV.
        val taken = File(folder.root, "lite/${DRM_PAGE + 2}.js.part/x").apply { mkdirs() }
        publish(DRM_PAGE + 2)
        assertThrows(IOException::class.java) { look(store()) }
        assertEquals(DRM_PAGE + 1, store().choose()?.page)
        assertArrayEquals(script, store().script(store().choose()!!))
        taken.parentFile!!.deleteRecursively()
        assertEquals(DRM_PAGE + 2, look(store()))
        assertEquals(DRM_PAGE + 2, store().choose()?.page)
    }

    @Test fun `a file damaged on the TV is not given to the page`() {
        publish(DRM_PAGE + 1)
        val store = store()
        look(store)
        File(folder.root, "lite/${DRM_PAGE + 1}.js").writeBytes("the pagE".toByteArray())
        assertNull(store.script(store.choose()!!))
        File(folder.root, "lite/${DRM_PAGE + 1}.js").delete()
        assertNull(store().choose())
    }

    @Test fun `a number is never lowered, a given up page never comes back`() {
        val store = store()
        publish(DRM_PAGE)
        assertNull(look(store))
        publish(DRM_PAGE + 4)
        assertEquals(DRM_PAGE + 4, look(store))
        publish(DRM_PAGE + 3)
        assertNull(look(store))
        store.reject(store.choose()!!)
        assertNull(store().choose())
        publish(DRM_PAGE + 4)
        assertNull(look(store()))
        publish(DRM_PAGE + 3)
        assertNull(look(store()))
        publish(DRM_PAGE + 5)
        assertEquals(DRM_PAGE + 5, look(store()))
        assertEquals(listOf("${DRM_PAGE + 5}.js", "state.json"), folder.root.resolve("lite").list()!!.sorted())
    }

    @Test fun `a page of another bridge is not taken`() {
        val store = store()
        publish(DRM_PAGE + 1, signed(DRM_PAGE + 1, min = DRM_BRIDGE + 1, max = DRM_BRIDGE + 1))
        assertNull(look(store))
        publish(DRM_PAGE + 2, signed(DRM_PAGE + 2, min = DRM_BRIDGE - 1, max = DRM_BRIDGE - 1))
        assertNull(look(store))
        publish(DRM_PAGE + 3, signed(DRM_PAGE + 3, min = DRM_BRIDGE, max = DRM_BRIDGE + 3))
        assertEquals(DRM_PAGE + 3, look(store))
    }

    @Test fun `without a net nothing changes and the site is asked again soon`() {
        publish(DRM_PAGE + 1)
        val store = store()
        look(store)
        val none = DrmUpdate(store, key) { _, _ -> throw IOException("no net") }
        now += DAY
        assertThrows(IOException::class.java) { none.look(now) }
        assertEquals(DRM_PAGE + 1, store.choose()!!.page)
        publish(DRM_PAGE + 2)
        val back = DrmUpdate(store, key) { name, _ -> site[name] }
        assertEquals(DRM_PAGE + 2, back.look(now + 1))
        assertNull(back.look(now + 2))
    }

    @Test fun `asked once a day, and not at all without a key`() {
        publish(DRM_PAGE + 1)
        val store = store()
        look(store)
        asked.clear()
        val update = DrmUpdate(store, key) { name, _ -> asked += name; site[name] }
        update.look(now + DAY - 1)
        assertTrue(asked.isEmpty())
        update.look(now + DAY)
        assertEquals(listOf("page.json"), asked)
        DrmUpdate(store, "") { name, _ -> asked += name; null }.look(now + 5 * DAY)
        assertEquals(1, asked.size)
    }

    @Test fun `a record that cannot be read is no page`() {
        File(folder.root, "lite").mkdirs()
        File(folder.root, "lite/state.json").writeText("{\"top\":")
        assertNull(store().choose())
        publish(DRM_PAGE + 1)
        assertEquals(DRM_PAGE + 1, look(store()))
    }

    @Test fun `what the signing script writes is read`() {
        // web/packages/drm/sign-android.mjs with a key made for this test and thrown away.
        val public = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEUZF0U0xxhw4Y6G22gmlGYYiH2/jh" +
            "YO+jhf4yTlxFynB4HC4YNHq6tEvnpa8/5V7g2q67PPqcgz4yNFHGkcoXgQ=="
        val payload = """{"what":"lite-android","page":1,"bridge":{"min":1,"max":1},""" +
            """"files":{"drm.js":{"size":128034,""" +
            """"sha256":"8772a5b37e1de60a6f6f3cbbbb18515739dc28ca1e1cf6e623dd6b3a78688c8c"}}}"""
        val sig = "MEUCIQCPJi2KBer0f0QFS6GrKz57RhbrJH1epGo5Hvi7L57I/gIgSq4xxKBct" +
            "5lGIG9Qpne/Eoyiu9o9ufjifBAPmppxzss="
        val text = JSONObject().put("payload", payload).put("sig", sig).toString()
        val sha = "8772a5b37e1de60a6f6f3cbbbb18515739dc28ca1e1cf6e623dd6b3a78688c8c"
        assertEquals(DrmRelease(1, 1, 1, 128034, sha), DrmRelease.of(text, public))
        assertNull(DrmRelease.of(text, key))
    }

    @Test fun `a connection cut in the middle of a file throws`() {
        assertThrows(IOException::class.java) { answer("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nhalf", 1_000) }
        assertNull(answer("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n", 1_000))
        assertNull(answer("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nlong!", 4))
        assertNotNull(answer("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nlong!", 5))
    }

    private fun answer(text: String, max: Int): ByteArray? = ServerSocket(0).use { server ->
        thread {
            server.accept().use {
                val from = it.getInputStream().bufferedReader()
                while (from.readLine().orEmpty().isNotEmpty()) Unit
                it.getOutputStream().write(text.toByteArray())
            }
        }
        DrmSiteFiles(OkHttpClient(), "http://127.0.0.1:${server.localPort}/").get("page.json", max)
    }
}
