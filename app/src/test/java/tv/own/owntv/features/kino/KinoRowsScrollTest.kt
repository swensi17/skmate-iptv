package tv.own.owntv.features.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.title.Pointer
import tv.own.owntv.ui.stage.Strip
import tv.own.owntv.ui.stage.wholeWindow

/** The rows of the hall under the remote: the one with the cursor whole with its heading, and no hole over it. */
class KinoRowsScrollTest {
    private val lead = 24f
    private val gap = 40f
    private val heading = 42f
    private val head = 60f
    private val least = 60f

    /** How far the fans stand under the top of their row. */
    private val deep = 16f

    /** Going on, the ten, studios, large stills, collections, fans, posters, posters. */
    private val rows = listOf(343f, 414f, 190f, 398f, 248f, 358f, 414f, 414f)
    private val fans = setOf(5)

    /** Goes over the rows of [path] and gives the row that stands on top at each. */
    private fun walk(window: Float, path: List<Int>, rows: List<Float> = this.rows): List<Int> {
        val tops = rows.runningFold(lead) { top, height -> top + height + gap }
        val spec = RowOnTop(head + lead, Pointer())
        var scrolled = 0f
        return path.map { at ->
            repeat(2) {
                val inSight = rows.indices.filter {
                    val top = tops[it] - scrolled
                    top < window && top + rows[it] > 0f
                }
                val isEnd = inSight.last() == rows.lastIndex
                val foot = if (isEnd) footUnder(inSight.map { rows[it] }, gap, lead, window, least) else least
                val most = (tops[rows.size] - gap + foot - window).coerceAtLeast(0f)
                val card = tops[at] + head + if (at in fans) deep else 0f
                val size = tops[at] + rows[at] - card
                scrolled = (scrolled + spec.calculateScrollDistance(card - scrolled, size, window)).coerceIn(0f, most)
            }
            val drawn = drawn(window, rows.indices.map { tops[it] - scrolled }, rows, at)
            val top = tops[at] - scrolled
            assertTrue("heading of row $at at $window", top >= drawn.top - 1f)
            assertTrue("foot of row $at at $window", top + rows[at] <= drawn.bottom + 1f)
            val first = rows.indices.first { tops[it] - scrolled >= drawn.top - 1f }
            assertTrue("no hole over row $first at $window", tops[first] - scrolled <= lead + 1f)
            first
        }
    }

    private fun drawn(window: Float, tops: List<Float>, rows: List<Float>, held: Int): Strip {
        val cards = tops.mapIndexed { i, top -> Strip(top + heading, top + rows[i]) }
        val parts = tops.map { Strip(it, it + heading) } + cards
        val inSight = parts.filter { it.bottom > 0f && it.top < window }
        return wholeWindow(window, inSight, kept = listOf(cards[held]), alone = false)
    }

    @Test
    fun `every row is whole with its heading on the way down and back`() {
        val down = rows.indices.toList()
        assertEquals("the last two fit together", listOf(0, 1, 2, 3, 4, 5, 6, 6), walk(1000f, down))
        assertEquals(listOf(6, 6, 5, 4, 3, 2, 1, 0), walk(1000f, down.reversed()))
    }

    @Test
    fun `windows of any height and a jump to the end`() {
        for (window in 560..1400 step 7) {
            walk(window.toFloat(), rows.indices + rows.indices.reversed())
            walk(window.toFloat(), listOf(7, 0, 5, 2, 7, 6))
        }
    }

    @Test
    fun `a hall of a row or two does not move`() {
        assertEquals(listOf(0, 0, 0), walk(1000f, listOf(0, 1, 0), listOf(414f, 414f)))
        assertEquals(listOf(0), walk(500f, listOf(0), listOf(414f)))
    }

    @Test
    fun `cards stay in sight when only their heading is cut`() {
        val tops = listOf(-20f, 434f)
        assertEquals(22f, drawn(900f, tops, listOf(414f, 414f), held = 1).top)
    }
}
