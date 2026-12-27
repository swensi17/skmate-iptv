package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.playlist.PlaylistDraft
import tv.own.owntv.features.mobile.playlist.playlistNameOf

class PlaylistNameTest {
    @Test fun `a picked file names its playlist`() {
        assertEquals("Дача", playlistNameOf("Дача.m3u8"))
        assertEquals("tv.home", playlistNameOf("tv.home.m3u"))
        assertEquals("list", playlistNameOf("folder/list"))
        assertEquals("", playlistNameOf(".m3u"))
        assertEquals("", playlistNameOf(null))
    }

    @Test fun `a playlist kept on the device has no link to show`() {
        assertTrue(PlaylistDraft(address = "/data/user/0/app/files/list.m3u").saved)
        assertFalse(PlaylistDraft(address = "https://example.com/list.m3u").saved)
        assertFalse(PlaylistDraft().saved)
    }
}
