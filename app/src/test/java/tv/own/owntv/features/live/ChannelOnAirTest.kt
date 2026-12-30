package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The channel on the air stays the same whatever the cursor passes over in the search and the guide. */
class ChannelOnAirTest {
    /** Nothing the search is given can tune a channel or name one to Live TV. */
    @Test
    fun theSearchCanOnlyAskWhatIsOn() {
        val asks = ChannelGuide::class.java.declaredMethods.filterNot { it.isSynthetic }.map { it.name }.toSet()
        assertEquals(setOf("getNowProgrammes", "getPreviewEngine", "scheduleFor", "ensureNowPlaying"), asks)
    }

    /** Search, its rows, Back, the guide over the picture, its rows, Back. */
    @Test
    fun searchThenGuideThenBackLeavesTheSameChannelPlaying() {
        var channel = "on air"
        val rest = { row: String, over: Boolean, busy: Boolean ->
            if (guideRowIsChosen(over, busy, gridFocused = true)) channel = row
        }
        // The search has no way to the channel (above); the guide over the picture opens on it and leaves it alone.
        rest("guide row", true, true)
        assertEquals("on air", channel)
        // The whole guide, the picture waiting in its corner.
        rest("another row", false, true)
        assertEquals("on air", channel)
        for (follows in listOf(true, false)) assertEquals("on air", returnTarget("on air", channel, follows))
    }

    @Test
    fun withNothingPlayingTheGuidePreviewsTheRowUnderTheCursor() {
        assertTrue(guideRowIsChosen(overPicture = false, playerBusy = false, gridFocused = true))
        assertFalse(guideRowIsChosen(overPicture = false, playerBusy = false, gridFocused = false))
    }
}
