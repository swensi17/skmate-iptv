package tv.own.owntv.core.backup

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SavedCopiesTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun File.copy(name: String, at: Long, text: String = "x") =
        File(this, name).apply { writeText(text); setLastModified(at) }

    @Test
    fun `the copies beside the last one come newest first`() {
        val dir = tmp.newFolder("tv")
        val old = dir.copy("a.own", 1_000_000)
        val last = dir.copy("d.own", 4_000_000)
        val mid = dir.copy("b.own", 2_000_000)
        val late = dir.copy("c.own", 3_000_000)
        dir.copy("film.mp4", 9_000_000)
        dir.copy("empty.own", 9_000_000, "")
        assertEquals(listOf(last, late, mid), SavedCopies.beside(last.path, null))
        assertEquals(listOf(last, late, mid, old), SavedCopies.beside(last.path, null, limit = 9))
    }

    @Test
    fun `a copy handed to another device is not offered, nor one whose folder is gone`() {
        val cache = tmp.newFolder("cache")
        val handed = File(cache, "remote").apply { mkdirs() }.copy("a.own", 1_000_000)
        assertEquals(emptyList<File>(), SavedCopies.beside(handed.path, cache))
        assertEquals(emptyList<File>(), SavedCopies.beside(File(tmp.root, "gone/a.own").path, cache))
        assertEquals(emptyList<File>(), SavedCopies.beside("", cache))
    }
}
