package tv.own.owntv.features.live

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey

class WatchedRecordTest {
    @Test
    fun listComesBackForTheSameChannel() {
        listOf(LiveKey.Favorites, LiveKey.History, LiveKey.Folder(7)).forEach { key ->
            assertEquals(key, watchedKey(watchedRecord(12, key), 12))
        }
    }

    @Test
    fun anotherChannelOrNothingGivesNoList() {
        assertNull(watchedKey(watchedRecord(12, LiveKey.Favorites), 1))
        assertNull(watchedKey("", 12))
    }

    @Test
    fun recordKeepsItsListWhicheverChannelItIsOf() {
        assertEquals(LiveKey.Favorites, recordedKey(watchedRecord(12, LiveKey.Favorites)))
        assertNull(recordedKey(""))
    }

    private var stored = watchedRecord(12, LiveKey.Favorites)
    private val watched = WatchedList({ stored }, { stored = it })

    /** The channel plays before its list is there; the box may be switched off right then (#5589). */
    @Test
    fun recordSurvivesTheStartUntilTheListIsBack() = runBlocking {
        watched.begin(12)
        watched.tuned(12, null)
        assertEquals(LiveKey.Favorites, watchedKey(stored, 12))
        assertTrue(watched.brings(12))
        watched.end()
        watched.tuned(12, LiveKey.Folder(7))
        assertEquals(LiveKey.Folder(7), watchedKey(stored, 12))
    }

    @Test
    fun anotherChannelTunedMeanwhileTakesTheRecord() = runBlocking {
        watched.begin(12)
        watched.tuned(30, LiveKey.All)
        assertFalse(watched.brings(12))
        assertEquals(LiveKey.All, watchedKey(stored, 30))
        watched.tuned(12, null)
        assertEquals("", stored)
    }
}
