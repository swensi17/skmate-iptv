package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.LiveKey
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.RemoteShortcutAction

class RemoteKeyLabelsTest {
    @Test
    fun everyActionHasANameOfItsOwn() {
        assertEquals(RemoteShortcutAction.entries.toSet(), REMOTE_ACTION_LOOK.keys)
        val names = REMOTE_ACTION_LOOK.values.map { it.first }
        assertEquals(names.size, names.toSet().size)
        LiveKeyAction.entries.forEach(::liveKeyActionIcon)
        LiveKey.entries.forEach(::liveKeyIcon)
    }

    @Test
    fun theUsualJobComesFirstAndOnlyAHeldKeyCanRepeatThePress() {
        assertEquals(LiveKeyAction.INFO, liveKeyChoices(LiveKey.OK).first())
        assertEquals(LiveKeyAction.AS_PRESS, liveKeyChoices(LiveKey.OK_LONG).first())
        assertFalse(LiveKeyAction.AS_PRESS in liveKeyChoices(LiveKey.OK))
        assertFalse(LiveKeyAction.VOLUME_UP in liveKeyChoices(LiveKey.OK_LONG))
        assertTrue(LiveKeyAction.REWIND in liveKeyChoices(LiveKey.LEFT_LONG))
        assertEquals(LiveKeyAction.LEAVE, liveKeyChoices(LiveKey.BACK).first())
        assertTrue(LiveKeyAction.CHANNEL_LIST in liveKeyChoices(LiveKey.BACK))
        assertFalse(LiveKeyAction.LEAVE in liveKeyChoices(LiveKey.OK))
        assertEquals(LiveKeyAction.CLOSE_APP, liveKeyChoices(LiveKey.BACK_LONG).first())
        assertTrue(LiveKeyAction.GUIDE in liveKeyChoices(LiveKey.BACK_LONG))
        assertFalse(LiveKeyAction.AS_PRESS in liveKeyChoices(LiveKey.BACK_LONG))
        assertFalse(LiveKeyAction.CLOSE_APP in liveKeyChoices(LiveKey.BACK))
    }
}
