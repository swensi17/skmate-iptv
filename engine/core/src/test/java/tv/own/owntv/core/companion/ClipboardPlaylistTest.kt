package tv.own.owntv.core.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardPlaylistTest {

    @Test
    fun oneAddressIsAPlaylistLink() {
        assertEquals(ClipboardPlaylist.Link("http://h/list.m3u"), ClipboardPlaylist.read("  http://h/list.m3u \n"))
        assertEquals(ClipboardPlaylist.Link("HTTPS://h/get.php?a=1"), ClipboardPlaylist.read("HTTPS://h/get.php?a=1"))
    }

    @Test
    fun aPlaylistsOwnTextIsKeptWhole() {
        val m3u = "#EXTM3U\n#EXTINF:-1,One\nhttp://h/1.m3u8"
        assertEquals(ClipboardPlaylist.Text(m3u), ClipboardPlaylist.read("﻿" + m3u))
    }

    @Test
    fun anythingElseIsNothing() {
        assertNull(ClipboardPlaylist.read(null))
        assertNull(ClipboardPlaylist.read("hello"))
        assertNull(ClipboardPlaylist.read("http://a http://b"))
        assertNull(ClipboardPlaylist.read("#EXTM3U\nno entries"))
    }
}
