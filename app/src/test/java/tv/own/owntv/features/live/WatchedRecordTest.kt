package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
