package tv.own.owntv.core.companion

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** The TV's side against the examples shared with LG, Samsung and the phone's page (engine/tools/lan makes them). */
class LanSealTest {
    private val examples = lanExamples()

    @Test
    fun `opens what the page closed`() {
        val all = examples.getJSONArray("send")
        assertTrue(all.length() > 0)
        for (i in 0 until all.length()) {
            val one = all.getJSONObject(i)
            val key = one.getString("key")
            assertEquals(one.getString("keyHeader"), LanSeal.id(key))
            assertEquals(one.getString("cipherKeyHex"), LanSeal.derive(key, LanSeal.SEND).joinToString("") { "%02x".format(it) })
            assertEquals(one.getString("plain"), LanSeal.unbox(key, LanSeal.SEND, one.getJSONObject("body").toString()))
        }
    }

    /** Made by the web app's own tools: LG and Samsung read the protocol the same way. */
    @Test
    fun `opens what the web app closed`() {
        val all = lanExamples("web-examples.json").getJSONArray("examples")
        assertTrue(all.length() > 0)
        for (i in 0 until all.length()) {
            val one = all.getJSONObject(i)
            val key = one.getString("key")
            assertEquals(one.getString("mark"), LanSeal.id(key))
            assertEquals(one.getString("json"), LanSeal.unbox(key, LanSeal.SEND, one.getJSONObject("body").toString()))
        }
    }

    @Test
    fun `refuses what was closed otherwise`() {
        val all = examples.getJSONArray("refuse")
        for (i in 0 until all.length()) {
            val one = all.getJSONObject(i)
            assertNull(one.getString("name"), LanSeal.unbox(one.getString("key"), LanSeal.SEND, one.getJSONObject("body").toString()))
        }
        for (junk in listOf("", "{}", "[]", "{\"v\":1}", "{\"v\":1,\"iv\":\"***\",\"data\":\"\"}")) {
            assertNull(junk, LanSeal.unbox(LanSeal.newKey(), LanSeal.SEND, junk))
        }
    }

    @Test
    fun `opens a file and what is said about it`() {
        val one = examples.getJSONObject("file")
        val key = one.getString("key")
        val header = JSONObject(one.getString("header"))
        val wanted = Base64.getUrlDecoder().decode(one.getString("file"))
        for ((info, name) in listOf(LanSeal.SEND to "body", LanSeal.TAKE to "taken")) {
            val sealed = Base64.getUrlDecoder().decode(one.getString(name))
            val mail = LanSeal.openFile(key, info, sealed)!!
            if (info == LanSeal.SEND) assertEquals(header.toString(), mail.fields.toString())
            else assertEquals("owntv-backup.own", mail.fields.getString("fileName"))
            assertArrayEquals(wanted, mail.file!!.bytes())
            // What is for one direction does not open in the other.
            assertNull(LanSeal.openFile(key, if (info == LanSeal.SEND) LanSeal.TAKE else LanSeal.SEND, sealed))
        }
    }

    @Test
    fun `closes a file anew each time and opens it again`() {
        val key = LanSeal.newKey()
        val file = ByteArray(300_000) { it.toByte() }
        val one = LanSeal.closeFile(key, LanSeal.TAKE, JSONObject().put("fileName", "a.own"), file)
        assertArrayEquals(file, LanSeal.openFile(key, LanSeal.TAKE, one)!!.file!!.bytes())
        assertNotEquals(LanSeal.b64(one), LanSeal.b64(LanSeal.closeFile(key, LanSeal.TAKE, JSONObject().put("fileName", "a.own"), file)))
        assertNull(LanSeal.openFile(key, LanSeal.TAKE, one.copyOf(one.size - 1)))
        assertNull(LanSeal.openFile(key, LanSeal.TAKE, ByteArray(20)))
    }

    @Test
    fun `a key is 256 random bits`() {
        val keys = List(200) { LanSeal.newKey() }
        assertEquals(200, keys.toSet().size)
        keys.forEach { assertEquals(32, Base64.getUrlDecoder().decode(it).size) }
    }
}

internal fun lanExamples(name: String = "test-vectors.json"): JSONObject =
    JSONObject(LanSealTest::class.java.getResource("/lan/$name")!!.readText())
