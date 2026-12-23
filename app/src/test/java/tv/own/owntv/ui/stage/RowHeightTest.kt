package tv.own.owntv.ui.stage

import org.junit.Assert.assertEquals
import org.junit.Test

/** A set number of channels on screen: that many whole rows, never one fewer. */
class RowHeightTest {

    /** What [wholeRowsOnly] leaves of the height. */
    private fun rowsShown(row: Int, available: Int, gap: Int) = (available + gap) / (row + gap)

    @Test
    fun `the wanted number of rows always fits`() {
        for (available in 500..2_100) {
            for (rows in 4..14) {
                val row = rowHeightFor(rows, available, gap = 8)
                assertEquals("$rows in $available", rows, rowsShown(row, available, gap = 8))
            }
        }
    }
}
