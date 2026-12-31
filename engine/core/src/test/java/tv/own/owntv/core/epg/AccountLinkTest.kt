package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An address with a playlist's account taken out of it and put back. */
class AccountLinkTest {
    private fun thereAndBack(url: String, login: String, password: String) {
        val open = AccountLink.strip(url, login, password)!!
        assertTrue(open, AccountLink.isOpen(open))
        assertFalse(open, login in open || password in open)
        assertEquals(url, AccountLink.fill(open, login, password))
    }

    @Test
    fun `every place of the account comes back as it was`() {
        thereAndBack("http://a.example/xmltv.php?username=viewer&password=s3cret77", "viewer", "s3cret77")
        thereAndBack("http://a.example/live/viewer/s3cret77/12.ts", "viewer", "s3cret77")
        thereAndBack("http://viewer:s3cret77@a.example/guide.xml", "viewer", "s3cret77")
        thereAndBack("http://a.example/xmltv.php?username=a%40b.c&password=p%2Fq%2B1", "a@b.c", "p/q+1")
    }

    @Test
    fun `a login that is its own password comes back`() =
        thereAndBack("http://a.example/xmltv.php?username=same77&password=same77", "same77", "same77")

    @Test
    fun `an account nobody knows is hidden and nothing else is`() {
        fun assertHidden(expected: String, url: String) = assertEquals(expected, AccountLink.hide(url))
        assertHidden(
            "http://a.example/live/{login}/{password}/5.ts",
            "http://a.example/live/who/secret/5.ts",
        )
        assertHidden(
            "http:\\/\\/a.example\\/movie\\/{login}\\/{password}\\/5.png",
            "http:\\/\\/a.example\\/movie\\/who\\/secret\\/5.png",
        )
        assertHidden(
            "http:\\/\\/{login}:{password}@a.example\\/5.png",
            "http:\\/\\/who:secret@a.example\\/5.png",
        )
        assertHidden(
            "http://a.example/xmltv.php?username={login}&password={password}&old=1",
            "http://a.example/xmltv.php?username=who&password=secret&old=1",
        )
        listOf("http://b.example/logos/live/news/5.png", "http://b.example/guide.xml?days=7", "http://b.example/a@2x.png").forEach {
            assertHidden(it, it)
        }
    }

    @Test
    fun `another address is left alone`() {
        assertNull(AccountLink.strip("http://b.example/guide.xml?page=1", "viewer", "1"))
        assertNull(AccountLink.strip("http://b.example/guide.xml", "viewer", "s3cret77"))
        assertNull(AccountLink.strip("http://b.example/guide.xml", null, null))
    }

    @Test
    fun `without a login there is nothing to put back`() {
        assertNull(AccountLink.fill("http://a.example/{login}/{password}", null, null))
        assertEquals("http://b.example/guide.xml", AccountLink.fill("http://b.example/guide.xml", null, null))
    }

    @Test
    fun `the guide waits for its own playlist and keeps its place`() {
        val open = "http://a.example/xmltv.php?username={login}&password={password}"
        val list = listOf(
            EpgSource(-1, "First", "http://first.example/e.xml"),
            EpgSource(-2, "Panel", open, lastError = "HTTP 401", playlist = 5),
            EpgSource(-3, "Other", open, playlist = 6),
        )
        val filled = WaitingGuide.filled(list, 5, "viewer", "s3cret77")
        assertEquals(listOf(-1L, -2L, -3L), filled.map { it.id })
        assertEquals("http://a.example/xmltv.php?username=viewer&password=s3cret77", filled[1].url)
        assertNull(filled[1].lastError)
        assertNull(filled[1].playlist)
        assertEquals(list[2], filled[2])
        assertEquals(filled, EpgSourceJson.parse(EpgSourceJson.write(filled)))
    }

    @Test
    fun `a removed guide keeps its playlist until the account is back`() {
        val gone = WaitingGuide.removed(5, "http://a.example/x?username={login}&password={password}")
        assertEquals(5L, WaitingGuide.playlistOf(gone))
        assertEquals("http://a.example/x?username=viewer&password=s3cret77", WaitingGuide.filled(gone, "viewer", "s3cret77"))
        assertNull(WaitingGuide.playlistOf("http://b.example/guide.xml"))
    }
}
