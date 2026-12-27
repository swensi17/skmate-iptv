package tv.own.owntv.features.mobile

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.kit.posterColumns

class PosterColumnsTest {
    @Test
    fun `a poster fits a low window whole`() {
        listOf(328f to 356f, 700f to 188f, 860f to 240f).forEach { (width, height) ->
            val n = posterColumns(width, height, text = 50f, gap = 12f)
            assertTrue("$width x $height", (width - 12f * (n - 1)) / n * 1.5f + 50f <= height)
        }
        assertEquals(2, posterColumns(328f, 420f, text = 60f, gap = 12f))
    }

    /** A row left out at the bottom edge looks like the end of the list. */
    @Test
    fun `no page of the phone leaves out a row cut by the edge`() {
        val root = File("src/main/java/tv/own/owntv/features/mobile")
        assertTrue(root.isDirectory)
        val hides = Regex("""\bwholeRow|\bWholeRows\s*\(|\bwholeLines\s*\(""")
        val found = root.walk().filter { it.extension == "kt" && hides.containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
