package tv.own.owntv.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTileLayoutTest {

    @Test
    fun usualLayoutIsStoredAsNothing() {
        assertEquals("", PlayerTileLayout.DEFAULT.encode())
        assertEquals(PlayerTile.entries, PlayerTileLayout.decode(null).shown)
    }

    @Test
    fun hiddenAndMovedTilesSurviveARoundTrip() {
        val layout = PlayerTileLayout.DEFAULT.toggled(PlayerTile.HISTORY).moved(PlayerTile.ASPECT, -20)
        val back = PlayerTileLayout.decode(layout.encode())
        assertFalse(PlayerTile.HISTORY in back.shown)
        assertTrue(back.all.indexOf(PlayerTile.ASPECT) < back.all.indexOf(PlayerTile.SUBTITLES))
        assertEquals(layout.shown, back.shown)
    }

    @Test
    fun aTileTheSavedOrderDoesNotNameIsShownAtTheEnd() {
        val back = PlayerTileLayout.decode("SLEEP_TIMER,-GUIDE,UNKNOWN")
        assertEquals(PlayerTile.SLEEP_TIMER, back.all.first())
        assertFalse(PlayerTile.GUIDE in back.shown)
        assertTrue(PlayerTile.CHANNEL_LIST in back.shown)
        assertEquals(PlayerTile.entries.size, back.all.size)
    }

    @Test
    fun aTileAtTheEndStaysWhenMovedFurther() {
        val last = PlayerTile.entries.last()
        assertEquals(PlayerTileLayout.DEFAULT, PlayerTileLayout.DEFAULT.moved(last, +1))
    }
}
