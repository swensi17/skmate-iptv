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
}
