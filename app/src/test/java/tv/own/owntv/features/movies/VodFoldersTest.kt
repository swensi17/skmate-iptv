package tv.own.owntv.features.movies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveCategoryEntry
import tv.own.owntv.features.live.LiveRailItem

/** The groups of an M3U playlist stand as folders with their number of films (#5203). */
class VodFoldersTest {
    private fun entry(key: LiveKey, count: Int?) =
        LiveCategoryEntry(LiveRailItem(key), "$key", null, null, count, null)

    private val own = listOf(entry(LiveKey.All, 14), entry(LiveKey.Favorites, 0), entry(LiveKey.History, 0))
    private val groups = listOf(entry(LiveKey.Folder(1), 5), entry(LiveKey.Folder(2), 9))

    @Test
    fun `a playlist file with groups opens on its folders`() {
        assertTrue(opensOnFolders(true, own + groups))
    }

    @Test
    fun `a portal, or a file with one group, opens on the films as before`() {
        assertFalse(opensOnFolders(false, own + groups))
        assertFalse(opensOnFolders(true, own + groups.take(1)))
    }

    @Test
    fun `empty folders are not shown, one not counted yet is`() {
        val tiles = folderTiles(own + groups + entry(LiveKey.Folder(3), null) + entry(LiveKey.Folder(4), 0))
        val shown = listOf(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(2), LiveKey.Folder(3))
        assertEquals(shown, tiles.map { it.item.key })
    }
}
