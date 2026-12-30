package tv.own.owntv.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveKeyMapTest {
    @Test
    fun untouchedKeysKeepTheirUsualJob() {
        val map = LiveKeyMap.DEFAULT
        assertEquals(LiveKeyAction.INFO, map[LiveKey.OK])
        assertEquals(LiveKeyAction.NEXT_CHANNEL, map[LiveKey.UP])
        assertEquals(LiveKeyAction.CHANNEL_LIST, map[LiveKey.LEFT])
        assertTrue(LiveKey.entries.none(map::isCustom))
        assertEquals("", map.encode())
    }

    @Test
    fun choiceSurvivesEncodeAndDecode() {
        val map = LiveKeyMap.DEFAULT.with(LiveKey.OK, LiveKeyAction.CHANNEL_LIST).with(LiveKey.LEFT, LiveKeyAction.REWIND)
        val back = LiveKeyMap.decode(map.encode())
        assertEquals(map, back)
        assertEquals(LiveKeyAction.CHANNEL_LIST, back[LiveKey.OK])
        assertTrue(back.isCustom(LiveKey.OK))
        assertFalse(back.isCustom(LiveKey.UP))
    }

    @Test
    fun pickingTheUsualJobAgainClearsTheChoice() {
        val map = LiveKeyMap.DEFAULT.with(LiveKey.OK, LiveKeyAction.CHANNEL_LIST).with(LiveKey.OK, LiveKeyAction.INFO)
        assertEquals(LiveKeyMap.DEFAULT, map)
    }

    @Test
    fun volumeOnTheSideKeysIsKept() {
        val map = LiveKeyMap.DEFAULT.with(LiveKey.LEFT, LiveKeyAction.VOLUME_DOWN).with(LiveKey.RIGHT, LiveKeyAction.VOLUME_UP)
        val back = LiveKeyMap.decode(map.encode())
        assertEquals(LiveKeyAction.VOLUME_DOWN, back[LiveKey.LEFT])
        assertEquals(LiveKeyAction.VOLUME_UP, back[LiveKey.RIGHT])
    }

    @Test
    fun unknownPartsAreDropped() {
        val map = LiveKeyMap.decode("OK=CHANNEL_LIST,FOO=BAR,UP=TELEPORT,broken,,DOWN=NOTHING")
        assertEquals(LiveKeyAction.CHANNEL_LIST, map[LiveKey.OK])
        assertEquals(LiveKeyAction.NEXT_CHANNEL, map[LiveKey.UP])
        assertEquals(LiveKeyAction.NOTHING, map[LiveKey.DOWN])
    }

    @Test
    fun aHeldKeyDoesWhatAPressDoesUntilChosen() {
        val held = LiveKey.entries.filter { it.isLong && it != LiveKey.BACK_LONG }
        assertEquals(LiveKey.entries.filterNot { it.isLong || it == LiveKey.BACK }, held.map { it.short })
        assertTrue(held.all { LiveKeyMap.DEFAULT[it] == LiveKeyAction.AS_PRESS })
        assertTrue(held.all { it.short.long == it })
        // Saved before keys could be held.
        assertEquals(LiveKeyAction.AS_PRESS, LiveKeyMap.decode("OK=CHANNEL_LIST")[LiveKey.OK_LONG])
    }

    @Test
    fun aJobForHoldingIsKeptApartFromThePress() {
        val map = LiveKeyMap.DEFAULT.with(LiveKey.OK_LONG, LiveKeyAction.FAVORITE)
        val back = LiveKeyMap.decode(map.encode())
        assertEquals("OK_LONG=FAVORITE", map.encode())
        assertEquals(LiveKeyAction.FAVORITE, back[LiveKey.OK_LONG])
        assertFalse(back.isCustom(LiveKey.OK))
    }

    @Test
    fun everyActionSurvivesSaving() {
        LiveKeyAction.entries.forEach { action ->
            val map = LiveKeyMap.DEFAULT.with(LiveKey.UP_LONG, action)
            assertEquals(action, LiveKeyMap.decode(map.encode())[LiveKey.UP_LONG])
        }
    }

    @Test
    fun backLeavesThePlayerAndHeldClosesTheAppUntilChosen() {
        assertEquals(LiveKeyAction.LEAVE, LiveKeyMap.DEFAULT[LiveKey.BACK])
        assertEquals(LiveKeyAction.CLOSE_APP, LiveKeyMap.DEFAULT[LiveKey.BACK_LONG])
        assertEquals(LiveKey.BACK_LONG, LiveKey.BACK.long)
        assertEquals(LiveKeyMap.DEFAULT, LiveKeyMap.decode("BACK_LONG=AS_PRESS"))
        val held = LiveKeyMap.decode(LiveKeyMap.DEFAULT.with(LiveKey.BACK_LONG, LiveKeyAction.GUIDE).encode())
        assertEquals(LiveKeyAction.GUIDE, held[LiveKey.BACK_LONG])
        assertFalse(held.isCustom(LiveKey.BACK))
        val map = LiveKeyMap.DEFAULT.with(LiveKey.BACK, LiveKeyAction.CHANNEL_LIST)
        assertEquals(LiveKeyAction.CHANNEL_LIST, LiveKeyMap.decode(map.encode())[LiveKey.BACK])
    }

    @Test
    fun aPressCannotDoWhatAPressDoes() {
        assertEquals(LiveKeyMap.DEFAULT, LiveKeyMap.decode("OK=AS_PRESS"))
    }

    @Test
    fun theOlderRewindSwitchGivesWayToAChoiceMadeForTheKey() {
        val shown = LiveKeyMap.DEFAULT.withRewinds(true)
        assertEquals(LiveKeyAction.REWIND, shown[LiveKey.LEFT])
        assertEquals(LiveKeyAction.FORWARD, shown[LiveKey.RIGHT])
        val chosen = LiveKeyMap.decode(shown.with(LiveKey.LEFT, LiveKeyAction.CHANNEL_LIST).encode())
        assertEquals(LiveKeyAction.CHANNEL_LIST, chosen[LiveKey.LEFT])
        assertEquals(LiveKeyAction.FORWARD, chosen[LiveKey.RIGHT])
        val own = LiveKeyMap.DEFAULT.with(LiveKey.LEFT, LiveKeyAction.PLAY_PAUSE)
        assertEquals(LiveKeyAction.PLAY_PAUSE, own.withRewinds(true)[LiveKey.LEFT])
        assertEquals(own, own.withRewinds(false))
    }
}
