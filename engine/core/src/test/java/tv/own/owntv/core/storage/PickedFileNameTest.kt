package tv.own.owntv.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Two providers' "playlist.m3u" are two playlists. */
class PickedFileNameTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun picked(text: String) = File(tmp.root, "playlist.m3u.part").apply { writeText(text) }

    @Test
    fun anotherFileOfTheSameNameIsKeptBesideTheFirst() {
        val named = File(tmp.root, "playlist.m3u").apply { writeText("one") }
        val kept = StorageAccess.keepUnderFreeName(picked("two"), named)!!
        assertNotEquals(named, kept)
        assertEquals("one", named.readText())
        assertEquals("two", kept.readText())
    }

    @Test
    fun theSameFilePickedAgainKeepsItsPlace() {
        val named = File(tmp.root, "playlist.m3u").apply { writeText("one") }
        val part = picked("one")
        assertEquals(named, StorageAccess.keepUnderFreeName(part, named))
        assertFalse(part.exists())
    }
}
