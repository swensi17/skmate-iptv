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
    }
}
