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

    @Test
    fun exitIsTheLastTileAlsoForAnOrderSavedBeforeItExisted() {
        assertEquals(PlayerTile.EXIT, PlayerTileLayout.DEFAULT.shown.last())
        assertEquals(PlayerTile.EXIT, PlayerTileLayout.decode("ASPECT,-GUIDE,SETTINGS").shown.last())
    }

    @Test
    fun searchCanBeTakenAwayAndMovedAndANewTileNeverStandsAfterAnExitThatIsLast() {
        val saved = PlayerTileLayout.decode("GUIDE,ASPECT,EXIT")
        assertEquals(PlayerTile.EXIT, saved.shown.last())
        assertTrue(PlayerTile.SEARCH in saved.shown)
        assertFalse(PlayerTile.SEARCH in PlayerTileLayout.decode(saved.toggled(PlayerTile.SEARCH).encode()).shown)
        val first = PlayerTileLayout.DEFAULT.moved(PlayerTile.SEARCH, -PlayerTile.entries.size)
        assertEquals(PlayerTile.SEARCH, PlayerTileLayout.decode(first.encode()).shown.first())
    }

    @Test
    fun anExtraTileStandsBeforeAnExitThatIsLast() {
        val usual = PlayerTileLayout.DEFAULT
        assertEquals(listOf("a", "extra", "exit"), usual.withExtra(listOf("a", "exit"), listOf("extra")))
        assertEquals(listOf("a", "exit"), usual.withExtra(listOf("a", "exit"), emptyList()))
        // Exit taken away or moved elsewhere: the extra one simply goes to the end.
        assertEquals(listOf("a", "extra"), usual.toggled(PlayerTile.EXIT).withExtra(listOf("a"), listOf("extra")))
        assertEquals(
            listOf("exit", "b", "extra"),
            usual.moved(PlayerTile.EXIT, -PlayerTile.entries.size).withExtra(listOf("exit", "b"), listOf("extra")),
        )
    }
}
