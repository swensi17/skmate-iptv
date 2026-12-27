package tv.own.owntv.ui.stage

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListEndsTest {

    @Test
    fun `rows fill the list and none is cut`() {
        // Every zoom from 70 to 150 %: a list of 850 design pixels with rows of 80, 92, 56 and 118.
        for (zoom in 70..150) {
            for ((row, gap) in listOf(80 to 0, 92 to 0, 92 to 6, 56 to 0, 118 to 6)) {
                val room = 850 * zoom / 90
                val usual = row * zoom / 90
                val fitted = fittedRow(room, usual, gap)
                val rows = (room + gap) / (fitted + gap)
                val left = room - (rows * (fitted + gap) - gap)
                assertTrue("$zoom $row $gap: $fitted under $usual", fitted >= usual)
                assertTrue("$zoom $row $gap: $left px empty under $rows rows", left in 0 until rows)
            }
        }
    }

    @Test
    fun `a list of a few large rows keeps them`() {
        assertEquals(300, fittedRow(1000, 300, 0))
        assertEquals("not measured yet", 80, fittedRow(0, 80, 0))
    }

    @Test
    fun `the end of an uneven column shows whole rows from edge to edge`() {
        // Ten rows; the window ends inside the third from the top.
        val sizes = intArrayOf(92, 92, 40, 92, 120, 92, 92, 40, 92, 92)
        val window = 700
        val shifts = endShifts(sizes, 0, window, 20)
        val total = sizes.sum() + shifts.last()
        val tops = sizes.indices.map { sizes.take(it).sum() + shifts[it] }
        val seenFrom = total - window
        assertTrue("a row begins right at the edge", seenFrom in tops)
        assertEquals("the last one ends at the other", total, tops.last() + sizes.last())
        assertEquals("what stands before them stays", 0, shifts[tops.indexOf(seenFrom)])
    }

    @Test
    fun `nothing moves where every row fits or the gaps would be wide`() {
        val rows = intArrayOf(100, 100, 100)
        assertArrayEquals(IntArray(3), endShifts(rows, 0, 400, 20))
        assertArrayEquals(IntArray(3), endShifts(rows, 0, 280, 20))
        assertArrayEquals(IntArray(0), endShifts(IntArray(0), 6, 280, 20))
        assertArrayEquals("not measured yet", IntArray(3), endShifts(rows, 0, 0, 20))
    }

    /** The empty strip under the last item came from each screen's own number: a list ends with [ListFoot] or less. */
    @Test
    fun `no list leaves an empty strip under its last row`() {
        val root = File("src/main/java/tv/own/owntv")
        assertTrue(root.isDirectory)
        val list = Regex("""\b(ListColumn|ListGrid)\s*\(|\blistScroll\(""")
        val edge = Regex("""bottom = (\d+)\.mpx""")
        val found = root.walk().filter { it.extension == "kt" && it.name !in OWN_EDGE }.flatMap { file ->
            val lines = file.readLines()
            lines.indices.filter { list.containsMatchIn(lines[it]) }.flatMap { at ->
                // The list's own arguments: up to the brace its rows open with.
                val near = at until minOf(at + LOOK, lines.size)
                val end = near.firstOrNull { lines[it].trimEnd().endsWith("{") } ?: at
                (at..end).mapNotNull { edge.find(lines[it]) }.filter { it.groupValues[1].toInt() > FOOT }
                    .map { "${file.name}:${at + 1}: ${it.value}" }
            }
        }.toList()
        assertEquals(emptyList<String>(), found)
    }

    private companion object {
        const val FOOT = 12
        const val LOOK = 30

        /** A page of text over a picture, not a list. */
        val OWN_EDGE = setOf("MediaDetailsScreen.kt")
    }
}
