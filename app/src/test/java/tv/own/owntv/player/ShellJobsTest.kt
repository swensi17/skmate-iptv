package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.RemoteShortcutAction

class ShellJobsTest {

    @Test
    fun aKeyCanOpenTheLibrary() {
        assertEquals(RemoteShortcutAction.OPEN_LIBRARY, SHELL_JOBS[LiveKeyAction.LIBRARY])
    }
}
