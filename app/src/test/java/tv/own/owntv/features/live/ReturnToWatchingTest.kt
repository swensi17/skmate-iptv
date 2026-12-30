package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReturnToWatchingTest {

    @Test
    fun aPreviewThatFollowsTheCursorDoesNotReplaceWhatWasWatched() {
        assertEquals("first", returnTarget(watched = "first", pane = "third", follows = true))
        assertEquals("first", returnTarget(watched = "first", pane = null, follows = true))
    }

    @Test
    fun aChannelPutInThePaneOnPurposeIsTheOneToReturnTo() {
        assertEquals("third", returnTarget(watched = "first", pane = "third", follows = false))
        assertEquals("first", returnTarget(watched = "first", pane = null, follows = false))
    }

    @Test
    fun nothingWatchedYetLeadsNowhere() {
        assertNull(returnTarget(watched = null, pane = "third", follows = true))
        assertNull(returnTarget(watched = null, pane = "third", follows = false))
    }

    /** The search stops the pane and never names a row to Live TV, so the list opens where it was left. */
    @Test
    fun theListOpensOnTheChannelThatWasOnAfterTheSearch() {
        for (follows in listOf(true, false)) {
            val kept = watchedOnLeaving(watched = "on air", pane = "on air", armed = true, follows = follows)
            assertEquals("on air", returnTarget(kept, pane = null, follows = follows))
        }
    }

    @Test
    fun aChannelThatPlayedOnlyInThePaneIsComeBackToAsWell() {
        assertEquals("pane", watchedOnLeaving(watched = null, pane = "pane", armed = true, follows = false))
        assertEquals("pane", watchedOnLeaving(watched = "full", pane = "pane", armed = true, follows = false))
        assertEquals("full", watchedOnLeaving(watched = "full", pane = null, armed = true, follows = false))
    }

    @Test
    fun aRowOnlyPassedOrRememberedIsNotWatched() {
        assertEquals("full", watchedOnLeaving(watched = "full", pane = "row", armed = true, follows = true))
        assertNull(watchedOnLeaving(watched = null, pane = "last run", armed = false, follows = false))
    }
}
