package tv.own.owntv.core.setup

import org.junit.Assert.assertEquals
import org.junit.Test

/** Chat #5676: every playlist from a file or the clipboard came in under the same name. */
class PlaylistNamesTest {
    @Test
    fun `a second playlist of one name gets a number`() {
        assertEquals("Мой плейлист", PlaylistNames.free("Мой плейлист", emptyList()))
        assertEquals("Мой плейлист 2", PlaylistNames.free("Мой плейлист", listOf("мой плейлист ")))
        assertEquals("Мой плейлист 3", PlaylistNames.free("Мой плейлист", listOf("Мой плейлист", "Мой плейлист 2", "Дача")))
    }

    @Test
    fun `a file gives its name without the folders and the ending`() {
        assertEquals("Дача", PlaylistNames.ofFile("/storage/emulated/0/Download/Дача.m3u8"))
        assertEquals("tv.2026", PlaylistNames.ofFile("tv.2026.M3U"))
        assertEquals("list", PlaylistNames.ofFile("C:\\tv\\list.m3u.gz"))
        assertEquals("", PlaylistNames.ofFile(".m3u"))
        assertEquals("", PlaylistNames.ofFile(""))
    }
}
