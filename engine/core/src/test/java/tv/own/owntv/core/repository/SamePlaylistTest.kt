package tv.own.owntv.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType

class SamePlaylistTest {
    private fun m3u(url: String, id: Long = 0) = SourceEntity(id = id, name = "TV", type = SourceType.M3U, url = url)

    private fun same(a: String, b: String) = assertEquals(playlistAddress(a), playlistAddress(b))

    private fun other(a: String, b: String) = assertNotEquals(playlistAddress(a), playlistAddress(b))

    @Test
    fun `a dropbox link copied again is the same playlist`() {
        val first = "https://www.dropbox.com/scl/fi/abc/tv.m3u?rlkey=k1&st=aaa&dl=0"
        same(first, "https://www.dropbox.com/scl/fi/abc/tv.m3u?rlkey=k1&st=bbb&dl=1")
        same(first, "https://WWW.Dropbox.com/scl/fi/abc/tv.m3u?rlkey=k1 ")
        same("https://dropbox.com/s/abc/tv.m3u?dl=1", "https://dropbox.com/s/abc/tv.m3u")
        same(first, "https://dropbox.com/scl/fi/abc/tv.m3u?raw=1&st=ccc&rlkey=k1")
        same("https://dropbox.com/a?b=1&rlkey=k", "https://dropbox.com/a?rlkey=k&b=1")
        other(first, "https://www.dropbox.com/scl/fi/abc/tv.m3u?rlkey=k2&st=aaa&dl=0")
        other(first, "https://www.dropbox.com/scl/fi/xyz/tv.m3u?rlkey=k1&st=aaa&dl=0")
    }

    @Test
    fun `any other address is compared whole, but for the case of its server`() {
        same("http://Host.test:8080/List.m3u", "HTTP://host.test:8080/List.m3u")
        other("http://host.test/List.m3u", "http://host.test/list.m3u")
        other("http://host.test/list.m3u?st=1", "http://host.test/list.m3u?st=2")
        other("http://notdropbox.com/a?dl=0", "http://notdropbox.com/a?dl=1")
        other("http://Me:Pass@host.test/a", "http://me:pass@host.test/a")
        assertEquals("/storage/TV/List.m3u", playlistAddress(" /storage/TV/List.m3u "))
    }

    @Test
    fun `another account on the same server is another playlist`() {
        val address = "http://host.test"
        val known = SourceEntity(id = 4, name = "A", type = SourceType.XTREAM, url = address, username = "one")
        assertEquals(4L, samePlaylist(listOf(known), known.copy(id = 0, name = "B", password = "new"))?.id)
        assertNull(samePlaylist(listOf(known), known.copy(id = 0, username = "two")))
        assertNull(samePlaylist(listOf(known), m3u(address)))
    }

    @Test
    fun `added again it gets the new address and keeps the rest`() {
        val known = m3u("https://dropbox.com/a?st=1", id = 7)
            .copy(name = "Mine", userAgent = "UA", syncMovies = false, lastSyncAt = 5)
        val added = m3u("https://dropbox.com/a?st=2").copy(name = "Other", epgUrl = "http://guide.test")
        val again = known.addedAgainAs(added)
        val wanted = known.copy(url = "https://dropbox.com/a?st=2", epgUrl = "http://guide.test", syncMovies = true)
        assertEquals(wanted, again)
    }
}
