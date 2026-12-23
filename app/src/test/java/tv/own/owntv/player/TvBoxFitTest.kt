package tv.own.owntv.player

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvBoxFitTest {
    @Test fun theFirstTileStopsTheKeyThatLeavesTheRowInBothDirections() {
        assertTrue(leavesRow(Key.DirectionLeft, first = true, last = false, LayoutDirection.Ltr))
        assertFalse(leavesRow(Key.DirectionRight, first = true, last = false, LayoutDirection.Ltr))
        // In Arabic the first tile is at the right: left goes on to the second one.
        assertFalse(leavesRow(Key.DirectionLeft, first = true, last = false, LayoutDirection.Rtl))
        assertTrue(leavesRow(Key.DirectionRight, first = true, last = false, LayoutDirection.Rtl))
        assertTrue(leavesRow(Key.DirectionLeft, first = false, last = true, LayoutDirection.Rtl))
        assertFalse(leavesRow(Key.DirectionUp, first = true, last = true, LayoutDirection.Ltr))
    }

    @Test fun theKeysStandInTheMiddleOfAWideRow() {
        assertEquals(655, middleAt(width = 1762, start = 330, middle = 452, end = 225, gap = 20))
    }

    @Test fun theKeysMoveAsideOrAboveInANarrowOne() {
        assertEquals(350, middleAt(width = 1100, start = 330, middle = 452, end = 225, gap = 20))
        assertEquals(303, middleAt(width = 1000, start = 0, middle = 452, end = 225, gap = 20))
        assertNull(middleAt(width = 544, start = 330, middle = 452, end = 225, gap = 20))
    }

    @Test fun theTitleKeepsAReadableWidth() {
        assertTrue(sharesLine(width = 1380, times = 435, gap = 16, least = 240))
        assertFalse(sharesLine(width = 388, times = 300, gap = 16, least = 240))
        assertTrue(sharesLine(width = 100, times = 0, gap = 16, least = 240))
    }
}
