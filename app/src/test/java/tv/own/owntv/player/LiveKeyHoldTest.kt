package tv.own.owntv.player

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.LiveKey
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.LiveKeyMap
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBinding
import tv.own.owntv.core.settings.RemoteShortcutPress
import tv.own.owntv.ui.components.RemoteShortcutEnvironment

class LiveKeyHoldTest {
    private val hold = LiveKeyHold()

    @Test
    fun okWithAnOwnJobWorksOnRelease() {
        val keys = LiveKeyMap.DEFAULT.with(LiveKey.OK, LiveKeyAction.CHANNEL_LIST)
        assertNull(down(keys, LiveKey.OK, 0))
        assertEquals(LiveKeyAction.CHANNEL_LIST, up(keys, LiveKey.OK, 100))
        assertNull(up(keys, LiveKey.OK, 200))
    }

    @Test
    fun anArrowWithAnOwnJobWorksOnPressAndRepeatsOnlyWhereThatMakesSense() {
        val louder = LiveKeyMap.DEFAULT.with(LiveKey.RIGHT, LiveKeyAction.VOLUME_UP)
        assertEquals(LiveKeyAction.VOLUME_UP, down(louder, LiveKey.RIGHT, 0))
        assertEquals(LiveKeyAction.VOLUME_UP, down(louder, LiveKey.RIGHT, 500, repeat = 1))
        assertNull(up(louder, LiveKey.RIGHT, 600))
        val guide = LiveKeyMap.DEFAULT.with(LiveKey.RIGHT, LiveKeyAction.GUIDE)
        assertEquals(LiveKeyAction.GUIDE, down(guide, LiveKey.RIGHT, 1_000))
        assertNull(down(guide, LiveKey.RIGHT, 1_500, repeat = 1))
    }

    @Test
    fun aKeyWithAJobForHoldingTellsThePressFromTheHoldOnRelease() {
        val keys = LiveKeyMap.DEFAULT.with(LiveKey.OK_LONG, LiveKeyAction.FAVORITE)
        assertNull(down(keys, LiveKey.OK, 0))
        assertTrue(hold.waits(keys, LiveKey.OK))
        assertEquals(LiveKeyAction.INFO, up(keys, LiveKey.OK, 200))
        assertFalse(hold.waits(keys, LiveKey.OK))
        assertNull(down(keys, LiveKey.OK, 1_000))
        assertNull(down(keys, LiveKey.OK, 1_700, repeat = 5))
        assertEquals(LiveKeyAction.FAVORITE, up(keys, LiveKey.OK, 1_800))
    }

    @Test
    fun aRepeatingJobRunsWhileTheKeyIsHeldAndNotAgainOnRelease() {
        val keys = LiveKeyMap.DEFAULT.with(LiveKey.UP_LONG, LiveKeyAction.VOLUME_UP)
        assertNull(down(keys, LiveKey.UP, 0))
        assertNull(down(keys, LiveKey.UP, 500, repeat = 1))
        assertEquals(LiveKeyAction.VOLUME_UP, down(keys, LiveKey.UP, 600, repeat = 2))
        assertEquals(LiveKeyAction.VOLUME_UP, down(keys, LiveKey.UP, 650, repeat = 3))
        assertNull(up(keys, LiveKey.UP, 700))
    }

    @Test
    fun onceItRewindsTheHoldGoesToTheTimeline() {
        val keys = LiveKeyMap.DEFAULT.with(LiveKey.LEFT_LONG, LiveKeyAction.REWIND)
        down(keys, LiveKey.LEFT, 0)
        assertTrue(hold.waits(keys, LiveKey.LEFT))
        assertEquals(LiveKeyAction.REWIND, down(keys, LiveKey.LEFT, 600, repeat = 2))
        assertFalse(hold.waits(keys, LiveKey.LEFT))
    }

    @Test
    fun aReleaseWithNoPressHereDoesNothing() {
        val keys = LiveKeyMap.DEFAULT.with(LiveKey.OK_LONG, LiveKeyAction.FAVORITE)
        assertNull(up(keys, LiveKey.OK, 5_000))
        down(keys, LiveKey.OK, 6_000)
        // The release was lost and the next press was somebody else's.
        hold.begin(KeyStep(LiveKey.OK, down = true, repeat = 0, atMs = 9_000))
        assertFalse(hold.waits(keys, LiveKey.OK))
    }

    @Test
    fun theUsualJobFollowsTheRewindSwitchAndTheReadingSide() {
        assertEquals(LiveKeyAction.CHANNEL_LIST, usualLiveAction(LiveKey.LEFT, rewinds = false, mirrored = false))
        assertEquals(LiveKeyAction.HISTORY, usualLiveAction(LiveKey.LEFT, rewinds = false, mirrored = true))
        assertEquals(LiveKeyAction.REWIND, usualLiveAction(LiveKey.LEFT, rewinds = true, mirrored = true))
        assertEquals(LiveKeyAction.FORWARD, usualLiveAction(LiveKey.RIGHT, rewinds = true, mirrored = false))
        assertEquals(LiveKeyAction.NEXT_CHANNEL, usualLiveAction(LiveKey.UP, rewinds = true, mirrored = false))
    }

    @Test
    fun untouchedKeysAreLeftToThePlayer() {
        assertTrue(LiveKey.entries.none { LiveKeyMap.DEFAULT.answers(it, bare = true) })
        val keys = LiveKeyMap.DEFAULT.with(LiveKey.OK_LONG, LiveKeyAction.FAVORITE)
        assertTrue(keys.answers(LiveKey.OK, bare = true))
        assertFalse(keys.answers(LiveKey.OK, bare = false))
    }

    @Test
    fun zeroWorksInFullScreenOnlyWithAJobAndNoNumberTyped() {
        val key = KeyEvent.KEYCODE_0
        val last = RemoteShortcutBinding(key, RemoteShortcutPress.SHORT, RemoteShortcutAction.PREVIOUS_CHANNEL)
        val on = RemoteShortcutEnvironment(enabled = true, bindings = listOf(last))
        assertTrue(zeroIsAssigned('0', "", key, on))
        assertFalse(zeroIsAssigned('0', "1", key, on))
        assertFalse(zeroIsAssigned('1', "", KeyEvent.KEYCODE_1, on))
        assertFalse(zeroIsAssigned('0', "", key, on.copy(enabled = false)))
        assertFalse(zeroIsAssigned('0', "", key, on.copy(bindings = emptyList())))
    }

    @Test
    fun theAppAndThePlayerNeverSendAJobToEachOther() {
        assertTrue(SHELL_JOBS.values.none { it in PLAYER_JOBS })
        assertTrue(PLAYER_JOBS.values.none { it in SHELL_JOBS })
    }

    private fun down(keys: LiveKeyMap, key: LiveKey, at: Long, repeat: Int = 0) =
        hold.step(keys, KeyStep(key, down = true, repeat, at), usualLiveAction(key, rewinds = false, mirrored = false))

    private fun up(keys: LiveKeyMap, key: LiveKey, at: Long): LiveKeyAction? {
        val usual = usualLiveAction(key, rewinds = false, mirrored = false)
        return hold.step(keys, KeyStep(key, down = false, repeat = 0, at), usual)
    }
}
