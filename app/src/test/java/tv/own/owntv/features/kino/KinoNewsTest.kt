package tv.own.owntv.features.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The film under the cursor is taken out of the catalogue: the cursor goes to the card beside it. */
class KinoNewsTest {
    private val old = listOf(line("top", "a", "b", "c"), line("new", "d"), line("best", "e", "a"))

    private fun line(id: String, vararg keys: String) = KinoLine(id, keys.toList())

    @Test
    fun `a card that is there keeps the cursor`() {
        assertEquals("top|b", besideGone("top|b", old, listOf(line("top", "c", "b"))))
        assertEquals("not a card of the page", "grid|b", besideGone("grid|b", old, old))
    }

    @Test
    fun `the next card, or the one before the last`() {
        assertEquals("top|c", besideGone("top|b", old, listOf(line("top", "a", "c"))))
        assertEquals("top|b", besideGone("top|c", old, listOf(line("top", "a", "b", "x"))))
        assertEquals("both are gone", "top|a", besideGone("top|b", old, listOf(line("top", "a"))))
    }

    @Test
    fun `a row of a category has a longer name`() {
        val rows = listOf(line("FILED|a", "x", "y"), line("FILED|a|b", "z"))
        assertEquals("FILED|a|x", besideGone("FILED|a|y", rows, listOf(line("FILED|a", "x"))))
        assertEquals("FILED|a|x", besideGone("FILED|a|b|z", rows, listOf(line("FILED|a", "x", "y"))))
    }

    @Test
    fun `the row beside one that is gone`() {
        val now = listOf(line("top", "a"), line("best", "e"))
        assertEquals("best|e", besideGone("new|d", old, now))
        assertEquals("top|a", besideGone("best|e", old, listOf(line("top", "a"))))
        assertNull(besideGone("best|e", old, emptyList()))
    }
}
