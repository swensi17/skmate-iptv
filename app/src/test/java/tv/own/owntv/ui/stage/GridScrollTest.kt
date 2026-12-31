package tv.own.owntv.ui.stage

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A grid of tall cards stops on whole rows: no hole over them, wherever the cursor goes. */
class GridScrollTest {
    private val lead = 14f
    private val gap = 30f
    private val row = 391f
    private val window = 968f
    private val steps = GridScroll(lead, gap)

    private fun top(index: Int) = lead + index * (row + gap)

    /** Walks the cursor through [path] of rows and gives where the list stands after each. */
    private fun walk(path: List<Int>, count: Int, height: Float = row, container: Float = window): List<Float> {
        var scrolled = 0f
        val end = lead + count * (height + gap) - gap + steps.foot(height, container) - container
        return path.map { i ->
            scrolled += steps.calculateScrollDistance(lead + i * (height + gap) - scrolled, height, container)
            scrolled = scrolled.coerceIn(0f, end.coerceAtLeast(0f))
            scrolled
        }
    }

    @Test
    fun `folders two rows high move by a whole row`() {
        val step = row + gap
        assertEquals(listOf(0f, 0f, step, 2 * step, 3 * step), walk(listOf(0, 1, 2, 3, 4), 5))
        val back = walk(listOf(4, 3, 2, 1, 0), 5)
        assertEquals("the first row stands on top again", listOf(3 * step, 3 * step, 2 * step, step, 0f), back)
    }

    @Test
    fun `three rows keep one ahead of the cursor`() {
        val step = 250f + gap
        assertEquals(listOf(0f, 0f, step, 2 * step, 2 * step), walk(listOf(0, 1, 2, 3, 4), 5, 250f))
        assertEquals(listOf(2 * step, 2 * step, step, 0f, 0f), walk(listOf(4, 3, 2, 1, 0), 5, 250f))
    }

    @Test
    fun `a target asked again while the list moves stays the same`() {
        val half = (row + gap) / 2f
        assertEquals("down", top(1), top(2) - half - steps.calculateScrollDistance(top(2) - half, row, window), 0.5f)
        assertEquals("up", top(0), top(0) - half - steps.calculateScrollDistance(top(0) - half, row, window), 0.5f)
    }

    @Test
    fun `one row that fits stands under the top edge`() {
        assertEquals(0f, steps.calculateScrollDistance(top(0), row, 420f))
        assertEquals(row + gap, steps.calculateScrollDistance(top(1), row, 420f))
    }

    @Test
    fun `a card with no line under its name moves the grid by a whole row too`() {
        val even = GridScroll(lead, gap, { row })
        val low = row - 22f
        assertEquals(0f, even.calculateScrollDistance(top(1), low, window))
        assertEquals(row + gap, even.calculateScrollDistance(top(2), low, window))
        assertEquals(-(row + gap), even.calculateScrollDistance(top(0) - row - gap, low, window))
    }

    @Test
    fun `a card of a row comes inside its free edges and no further`() {
        val along = AlongRow(before = 84f, after = 64f)
        val across = 1920f
        assertEquals("in sight", 0f, along.calculateScrollDistance(900f, 196f, across))
        assertEquals("over the end", 40f, along.calculateScrollDistance(across - 64f - 196f + 40f, 196f, across))
        assertEquals("over the start", -71f, along.calculateScrollDistance(13f, 196f, across))
        // Asked again on the way it still leads to the same place.
        assertEquals("halfway", 20f, along.calculateScrollDistance(across - 64f - 196f + 20f, 196f, across))
    }

    /** Rows of posters with a heading, the heading of the folders, the folders: where each stands in the whole list. */
    private val picks = listOf(516f, 516f, 48f, 396f, 396f, 396f, 396f)
    private val tops = picks.runningFold(lead) { top, height -> top + height + gap }

    /** Moves the cursor to the poster of a row (under its heading) or to a folder and gives what is on top at rest. */
    private fun shelves(path: List<Int>, container: Float = window): List<Int> {
        var scrolled = 0f
        val uneven = GridScroll(lead, gap) {
            picks.indices.map { Strip(tops[it] - scrolled, tops[it] + picks[it] - scrolled) }
                .filter { it.bottom > 0f && it.top < container }
        }
        return path.map { i ->
            val heading = if (picks[i] == 516f) 48f else 0f
            repeat(3) {
                scrolled += uneven.calculateScrollDistance(tops[i] + heading - scrolled, picks[i] - heading, container)
            }
            val strips = picks.indices.map { Strip(tops[it] - scrolled, tops[it] + picks[it] - scrolled) }
            val window = wholeWindow(container, strips)
            val row = tops[i] - scrolled
            assertTrue("row $i is drawn whole", row >= window.top - 1f && row + picks[i] <= container + 1f)
            assertTrue("no hole over the rows", window.top <= lead)
            tops.indexOfFirst { abs(it - scrolled - lead) <= 1f }
        }
    }

    @Test
    fun `a row of posters is not hidden by its cut heading`() {
        assertEquals(listOf(0, 1, 2, 2, 4), shelves(listOf(0, 1, 3, 4, 5)))
        assertEquals("back up", listOf(0, 1, 2, 2, 1, 0), shelves(listOf(0, 1, 3, 4, 1, 0)))
    }

    @Test
    fun `a low screen shows the whole row of the cursor`() {
        assertEquals(listOf(0, 1, 3, 4, 3, 1), shelves(listOf(0, 1, 3, 4, 3, 1), 560f))
    }
}
