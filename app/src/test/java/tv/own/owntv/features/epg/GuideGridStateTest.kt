package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideGridStateTest {
    private val measure = GuideMeasure(view = 7 * STRIDE - GAP, row = STRIDE - GAP, gap = GAP)
    private var read = setOf<Long>()
    private val grid = GuideGridState()

    private fun show(ids: List<Long>) {
        val row = listOf(programme(0, 60))
        grid.show(GuideRows(ids.map(::channel), 0L, 600 * MINUTE, programmes = { ch -> row.takeIf { ch.id in read } }))
    }

    private fun open(count: Long = 100) {
        show((0 until count).toList())
        grid.place(List(measure.places) { GuideSlot() }, measure)
        grid.onFocus(true)
        grid.setTime(MINUTE)
    }

    private fun shown() = grid.slots.filter { it.row != NO_ROW }.sortedBy { it.row }

    @Test
    fun `a step changes the row that comes in and leaves the others in their places`() {
        open()
        grid.move(20)
        val were = shown().associate { it.row to it }
        grid.move(21, isHeld = true)
        assertEquals((16L..22L).toList(), shown().map { it.channel?.id })
        assertTrue(shown().filter { it.row in were }.all { were[it.row] === it })
        assertEquals(listOf(21), shown().filter { it.cursor != NO_CURSOR }.map { it.row })
    }

    @Test
    fun `under a held key reading waits for the end`() {
        open()
        grid.move(1, isHeld = true)
        assertTrue(grid.need.isHeld)
        grid.rest()
        assertEquals(false, grid.need.isHeld)
        grid.move(50)
        grid.move(30)
        assertEquals(false, grid.need.isDown)
    }

    @Test
    fun `the cursor stays on its channel when the list changes behind it`() {
        open()
        grid.move(40)
        show((30L until 100L).toList())
        assertEquals(40L, grid.channel?.id)
        assertEquals(10, grid.focused)
        assertTrue(shown().any { it.row == 10 })
    }

    @Test
    fun `programmes come into the rows that wait for them`() {
        open()
        assertNull(grid.programmes)
        read = setOf(0L)
        grid.refresh()
        assertEquals(1, grid.programmes?.size)
        assertEquals("0", grid.picked(now = 0L)?.second?.title)
    }

    /** The guide is read anew every few minutes: the rows went grey and the cursor to the start. */
    @Test
    fun `a guide read anew under the hand changes nothing but what is new`() {
        read = (0L..99L).toSet()
        open()
        grid.move(40)
        grid.setTime(30 * MINUTE)
        val top = grid.top
        read = emptySet()
        grid.askAgain()
        show((0L until 100L).toList())
        assertEquals(listOf(40, 30 * MINUTE, top), listOf(grid.focused, grid.cursor, grid.top))
        assertTrue("what was there stays while it is read", shown().all { it.cells != null })
        assertEquals("0", grid.picked(now = 0L)?.second?.title)
    }

    @Test
    fun `a finger stops between two rows only until it lets go`() {
        open()
        assertEquals(130f, grid.drag(130f))
        assertEquals(8, shown().size)
        grid.settle()
        assertEquals(STRIDE.toFloat(), grid.top)
        assertEquals(1, grid.rowAt(10f))
    }

    /** At the largest font two rows fit; the list stopped half a row off, and only one of them was shown. */
    @Test
    fun `the rows stop whole however few fit`() {
        for (fit in 1..7) {
            val few = GuideMeasure(view = fit * STRIDE - GAP, row = STRIDE - GAP, gap = GAP)
            for (step in 0 until 12 * 12) {
                val row = step / 12
                val from = step % 12
                val top = few.topFor(row, from * STRIDE.toFloat(), count = 12)
                assertEquals("$fit rows, row $row", 0f, top % STRIDE)
                assertTrue("$fit rows, row $row from $from", row * STRIDE - top in 0f..(fit - 1f) * STRIDE)
            }
        }
    }

    @Test
    fun `the rows on screen are read before those further on`() {
        val rows = (0..99).toList()
        val down = rows.needed(GuideNeed(first = 10, last = 16))
        assertEquals((16 downTo 10) + (17..26), down)
        val up = rows.needed(GuideNeed(first = 4, last = 10, isDown = false))
        assertEquals((4..10) + (3 downTo 0), up)
        assertEquals((99 downTo 93).toList(), rows.needed(GuideNeed(first = 93, last = 99)))
        assertEquals(emptyList<Int>(), emptyList<Int>().needed(GuideNeed()))
    }

    private companion object {
        const val GAP = 8
        const val STRIDE = 88
    }
}
