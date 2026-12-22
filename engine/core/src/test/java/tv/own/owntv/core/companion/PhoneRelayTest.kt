package tv.own.owntv.core.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.model.SourceType

class PhoneRelayTest {

    @Test
    fun anM3uFromThePhoneIsAPlaylistByAddress() {
        val p = PhoneRelay.toPayload(JSONObject("""{"kind":"m3u","url":"http://h/list.m3u","name":"Дом"}"""))!!
        assertEquals(SourceType.M3U, p.type)
        assertEquals("http://h/list.m3u", p.server)
        assertEquals("Дом", p.name)
    }

    @Test
    fun anXtreamAccountKeepsServerUserAndPassword() {
        val p = PhoneRelay.toPayload(JSONObject("""{"kind":"xtream","server":"http://h:8080","user":"u","password":"p","name":"X"}"""))!!
        assertEquals(SourceType.XTREAM, p.type)
        assertEquals("http://h:8080", p.server)
        assertEquals("u", p.user)
        assertEquals("p", p.pass)
    }

    @Test
    fun anythingElseIsNotAPlaylist() {
        assertNull(PhoneRelay.toPayload(JSONObject("""{"kind":"backup","data":"…"}""")))
        assertNull(PhoneRelay.toPayload(JSONObject("""{"kind":"m3u","url":""}""")))
    }

    @Test
    fun theQrLeadsToTheSitesPageWithTheCode() {
        assertEquals("https://skmate.uz/add/?c=123456", PhoneRelay.Code("123456", "s", 0L).pageUrl)
        val url = PhoneRelay.Code("123456", "s", 0L, ByteArray(32) { it.toByte() }).pageUrl
        assertEquals(43, url.substringAfter("#k=").length)
    }

    private val key = ByteArray(32) { (it * 7).toByte() }

    /** Sealed as the phone page seals it: AES-256-GCM, 12-byte nonce, "skmate-pair-v1:" + code as AAD. */
    private fun seal(code: String, json: String, k: ByteArray = key): JSONObject {
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(k, "AES"), javax.crypto.spec.GCMParameterSpec(128, nonce))
        c.updateAAD("skmate-pair-v1:$code".toByteArray())
        val box = c.doFinal(json.toByteArray())
        return JSONObject().put("kind", "enc").put("n", PhoneRelay.b64(nonce)).put("b", PhoneRelay.b64(box))
    }

    private val playlist = """{"kind":"m3u","url":"http://h.tv/list.m3u","name":"Дом"}"""

    @Test
    fun aSealedPlaylistOpensWithItsKeyAndCode() {
        val p = PhoneRelay.received(PhoneRelay.Code("111111", "s", 0L, key), seal("111111", playlist))!!
        assertEquals("http://h.tv/list.m3u", p.server)
        assertEquals("Дом", p.name)
    }

    @Test
    fun aPlaylistFromAComputerOpensWithTheTypedKey() {
        val short = PhoneRelay.typedKey("ABCD2345", "123456")
        assertEquals("WV_76QQZqP96HaqbUovNJCPtdqoy8uNRbfutwtg3RYU", PhoneRelay.b64(short)) // the same value the web app and the page make
        val sent = seal("123456", playlist, short)
        assertEquals("http://h.tv/list.m3u", PhoneRelay.received(PhoneRelay.Code("123456", "s", 0L, key, "ABCD2345"), sent)?.server)
        assertNull(PhoneRelay.received(PhoneRelay.Code("123456", "s", 0L, key, "ABCD2346"), sent))
    }

    @Test
    fun aCodeWithAKeyTakesNothingElse() {
        val code = PhoneRelay.Code("111111", "s", 0L, key)
        assertNull(PhoneRelay.received(code, JSONObject(playlist))) // open
        assertNull(PhoneRelay.received(code, seal("222222", playlist))) // another code
        assertNull(PhoneRelay.received(code, seal("111111", playlist, ByteArray(32)))) // another key
        val changed = seal("111111", playlist)
        val b = changed.getString("b")
        changed.put("b", (if (b[3] == 'A') "B" else "A").let { b.substring(0, 3) + it + b.substring(4) })
        assertNull(PhoneRelay.received(code, changed)) // a byte changed
        assertNull(PhoneRelay.received(code, seal("111111", """{"kind":"m3u","url":"hello"}"""))) // not a playlist
    }

    @Test
    fun aCodeWithoutAKeyTakesTheOpenWayOnly() {
        val old = PhoneRelay.Code("111111", "s", 0L)
        assertEquals("http://h.tv/list.m3u", PhoneRelay.received(old, JSONObject(playlist))?.server)
        assertNull(PhoneRelay.received(old, seal("111111", playlist)))
    }
}
