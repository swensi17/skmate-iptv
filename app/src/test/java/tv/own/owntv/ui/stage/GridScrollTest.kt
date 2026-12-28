package tv.own.owntv.ui.stage

import org.junit.Assert.assertEquals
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
}
