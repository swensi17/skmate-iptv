package tv.own.owntv.core.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType

class NewReadingTest {
    private val installed = 1_000_000L

    private fun playlist(readAt: Long?, type: SourceType = SourceType.M3U) =
        SourceEntity(id = 1, name = "p", type = type, url = "/sdcard/Download/p.m3u", lastSyncAt = readAt)

    @Test
    fun `a playlist just added is not read twice`() {
        assertFalse(needsNewReading(playlist(readAt = installed + 1), installed))
    }

    @Test
    fun `a playlist an older build read is read again once`() {
        assertTrue(needsNewReading(playlist(readAt = installed - 1), installed))
        assertTrue(needsNewReading(playlist(readAt = null), installed))
    }

    @Test
    fun `only text playlists have this parser`() {
        assertFalse(needsNewReading(playlist(readAt = 0, type = SourceType.XTREAM), installed))
    }
}
