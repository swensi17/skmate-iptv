package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.settings.ChNavLimits
import tv.own.owntv.core.settings.RemoteShortcutAction

class PageViewTest {
    private val screen = PageView(first = 20, rows = 12)

    @Test
    fun aPageIsWhatTheListShowsUnlessTheViewerSetANumber() {
        assertEquals(12, pageStep(ChNavLimits.PAGE, screen))
        assertEquals(36, pageStep(ChNavLimits.PAGE, screen.copy(perRow = 3)))
        assertEquals(7, pageStep(7, screen))
        assertEquals(ChNavLimits.DEFAULT_SKIP, pageStep(ChNavLimits.PAGE, null))
        assertEquals(1, pageStep(ChNavLimits.PAGE, PageView(first = 0, rows = 0)))
    }

    @Test
    fun aSavedNumberStaysAndNothingSavedMeansAScreen() {
        assertEquals(ChNavLimits.PAGE, ChNavLimits.skipOf(null))
        assertEquals(10, ChNavLimits.skipOf(10))
        assertEquals(ChNavLimits.HARD_MAX, ChNavLimits.skipOf(5_000))
        assertEquals(ChNavLimits.PAGE, ChNavLimits.skipOf(-3))
    }

    @Test
    fun aPageStopsAtTheEndsAndNeverGoesRound() {
        assertEquals(37, target(RemoteShortcutAction.PAGE_TOWARD_LAST, 25))
        assertEquals(13, target(RemoteShortcutAction.PAGE_TOWARD_FIRST, 25))
        assertEquals(0, target(RemoteShortcutAction.PAGE_TOWARD_FIRST, 5))
        assertEquals(99, target(RemoteShortcutAction.PAGE_TOWARD_LAST, 95))
        assertEquals(99, target(RemoteShortcutAction.PAGE_TOWARD_LAST, 99))
        assertEquals(0, pageTarget(RemoteShortcutAction.PAGE_TOWARD_LAST, 0, -1, 12, jumps = true))
    }

    @Test
    fun jumpsGoToTheEndsWhereTheListAllowsThem() {
        assertEquals(0, target(RemoteShortcutAction.JUMP_TO_FIRST, 50))
        assertEquals(99, target(RemoteShortcutAction.JUMP_TO_LAST, 50))
        assertEquals(50, pageTarget(RemoteShortcutAction.JUMP_TO_LAST, 50, 99, 12, jumps = false))
    }

    @Test
    fun theCursorKeepsItsHeightOnTheScreen() {
        assertEquals(32, screen.firstAfter(from = 25, to = 37))
        assertEquals(8, screen.firstAfter(from = 25, to = 13))
        // Near the top there is less than a page left.
        assertEquals(0, PageView(first = 3, rows = 12).firstAfter(from = 10, to = 0))
        // The cursor was scrolled out of sight.
        assertEquals(62, screen.firstAfter(from = 50, to = 62))
    }

    @Test
    fun aHeadingIsSteppedOver() {
        val headings = setOf(0, 10, 11)
        val fits = { i: Int -> i !in headings }
        assertEquals(12, nearestFit(10, 20, forward = true, fits))
        assertEquals(9, nearestFit(11, 20, forward = false, fits))
        assertEquals(1, nearestFit(0, 20, forward = false, fits))
        assertEquals(9, nearestFit(11, 11, forward = true, fits))
        assertNull(nearestFit(0, 5, forward = true) { false })
    }

    private fun target(action: RemoteShortcutAction, from: Int) = pageTarget(action, from, 99, 12, jumps = true)
}
