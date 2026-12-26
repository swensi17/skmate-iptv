package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.kit.RowSpan
import tv.own.owntv.features.mobile.kit.posterColumns
import tv.own.owntv.features.mobile.kit.restBy
import tv.own.owntv.features.mobile.kit.wholeIn
import tv.own.owntv.features.mobile.kit.wholeLines

class WholeLinesTest {
    @Test
    fun `a row cut by either edge does not show at rest`() {
        assertFalse(RowSpan(0f, 60f).isCut(200f))
        assertFalse(RowSpan(140f, 60f).isCut(200f))
        assertTrue(RowSpan(160f, 60f).isCut(200f))
        assertTrue(RowSpan(-20f, 60f).isCut(200f))
    }

    @Test
    fun `a row larger than the window is shown in parts`() = assertFalse(RowSpan(-20f, 400f).isCut(200f))

    @Test
    fun `rounding is not a cut`() = assertFalse(RowSpan(140.6f, 60.4f).isCut(200f))

    @Test
    fun `the list settles on the nearer edge of the first row`() {
        fun rows(first: Float) = List(5) { RowSpan(first + it * 60f, 60f) }
        assertEquals(-20f, rows(-20f).restBy(200f))
        assertEquals(15f, rows(-45f).restBy(200f))
        assertEquals(0f, rows(0f).restBy(200f))
    }

    @Test
    fun `at its end the list stays with the last row in sight`() {
        // Eight rows of 60 in a window of 200, moved to the end: the first one in sight is cut.
        val rows = List(8) { RowSpan(200f - 8 * 60f + it * 60f, 60f) }
        assertTrue(rows.any { it.crossesStart(200f) })
        assertEquals(0f, rows.restBy(200f, end = true))
        assertFalse(rows.last().isCut(200f))
    }

    @Test
    fun `after settling only whole rows are left at the start`() {
        val moved = List(8) { RowSpan(-45f + it * 60f, 60f) }
        val by = moved.restBy(200f)
        assertFalse(moved.map { it.copy(start = it.start - by) }.any { it.crossesStart(200f) })
    }

    @Test
    fun `the ground of a card ends with its last whole row`() {
        val rows = List(6) { RowSpan(20f + it * 60f, 60f) }
        assertEquals(RowSpan(20f, 180f), rows.wholeIn(210f))
        assertEquals(RowSpan(20f, 360f), rows.wholeIn(400f))
        // Scrolled to the end: the row cut at the top has no ground either.
        assertEquals(RowSpan(20f, 180f), List(6) { RowSpan(-160f + it * 60f, 60f) }.wholeIn(200f))
        assertEquals(null, List(2) { RowSpan(180f + it * 60f, 60f) }.wholeIn(200f))
    }

    @Test
    fun `a long text is drawn from its first whole line to its last`() {
        val bottoms = List(20) { (it + 1) * 20f }
        assertEquals(0f..100f, wholeLines(bottoms, start = 0f, window = 110f))
        assertEquals(40f..140f, wholeLines(bottoms, start = -30f, window = 115f))
    }

    @Test
    fun `a poster fits a low window whole`() {
        listOf(328f to 356f, 700f to 188f, 860f to 240f).forEach { (width, height) ->
            val n = posterColumns(width, height, text = 50f, gap = 12f)
            assertTrue("$width x $height", (width - 12f * (n - 1)) / n * 1.5f + 50f <= height)
        }
        assertEquals(2, posterColumns(328f, 420f, text = 60f, gap = 12f))
    }
}
