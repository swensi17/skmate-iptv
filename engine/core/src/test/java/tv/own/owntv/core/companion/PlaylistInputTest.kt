package tv.own.owntv.core.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistInputTest {

    @Test
    fun realAddressesPass() {
        assertEquals("http://h.tv/list.m3u", PlaylistInput.url(" http://h.tv/list.m3u "))
        assertEquals("https://u:p@h.tv:8080/get.php?a=1", PlaylistInput.url("https://u:p@h.tv:8080/get.php?a=1"))
        assertEquals("http://192.168.1.5:8000/x.m3u|User-Agent=VLC 3", PlaylistInput.url("http://192.168.1.5:8000/x.m3u|User-Agent=VLC 3"))
        assertEquals("http://h.tv/list.m3u", PlaylistInput.url("h.tv/list.m3u"))
        assertEquals("http://localhost/x", PlaylistInput.url("localhost/x"))
        assertEquals("http://box:8080/x", PlaylistInput.url("box:8080/x"))
    }

    @Test
    fun rubbishIsTurnedAway() {
        assertNull(PlaylistInput.url("javascript:alert(1)"))
        assertNull(PlaylistInput.url("data:text/html,x"))
        assertNull(PlaylistInput.url("ftp://h.tv/x"))
        assertNull(PlaylistInput.url("file:///etc/passwd"))
        assertNull(PlaylistInput.url("hello"))
        assertNull(PlaylistInput.url("http://h.tv/a b"))
        assertNull(PlaylistInput.url("http://h.tv/<x>"))
        assertNull(PlaylistInput.url("http://" + "a".repeat(2100)))
    }

    @Test
    fun loginsAndNames() {
        assertEquals("user", PlaylistInput.login(" user "))
        assertNull(PlaylistInput.login(""))
        assertNull(PlaylistInput.login("a\u0000b"))
        assertNull(PlaylistInput.login("x".repeat(129)))
        assertEquals("Дом", PlaylistInput.name("До\u0007м"))
        assertEquals(60, PlaylistInput.name("я".repeat(80)).length)
    }
}
