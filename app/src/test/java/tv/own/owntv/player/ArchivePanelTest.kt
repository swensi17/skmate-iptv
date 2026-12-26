package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchivePanelTest {

    @Test
    fun okInAnArchiveOpensTheTimelineAndAtLiveTheTiles() {
        assertTrue(opensOnTimeline(canWind = true, offsetSec = 3600))
        assertFalse(opensOnTimeline(canWind = true, offsetSec = null))
        assertFalse("nothing to wind", opensOnTimeline(canWind = false, offsetSec = 3600))
    }

    @Test
    fun recentlyWatchedChannelsAreNotUnderAnArchive() {
        val recents = listOf("one", "two")
        assertEquals(recents, recentsBehindLive(recents, offsetSec = null))
        assertEquals(emptyList<String>(), recentsBehindLive(recents, offsetSec = 3600))
    }
}
