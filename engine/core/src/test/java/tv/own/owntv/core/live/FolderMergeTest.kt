package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderMergeTest {
    @Test
    fun sameNamesAcrossPlaylistsBecomeOneFolder() {
        val merged = mergeFoldersByName(listOf(1L to "News", 2L to "Kids", 11L to " news ", 12L to "Kids", 13L to "Sport"))
        assertEquals(listOf(1L, 2L, 13L), merged.keys.toList())
        assertEquals(listOf(1L, 11L), merged[1L])
        assertEquals(listOf(2L, 12L), merged[2L])
        assertEquals(listOf(13L), merged[13L])
    }

    @Test
    fun onePlaylistIsUnchanged() {
        val merged = mergeFoldersByName(listOf(1L to "A", 2L to "B"))
        assertEquals(mapOf(1L to listOf(1L), 2L to listOf(2L)), merged)
    }

    @Test
    fun aFolderIsShownUnderTheFirstOfItsName() {
        val merged = mapOf(1L to listOf(1L, 11L))
        assertEquals(1L, railFolderId(merged, 11L))
        assertEquals(1L, railFolderId(merged, 1L))
        assertEquals(5L, railFolderId(merged, 5L))
    }

    @Test
    fun anotherPlaylistNeverKeepsTheFormerOnesFolder() {
        val second = listOf(11L to "news ", 12L to "Films")
        assertEquals(LiveKey.Folder(11L), folderAfterSwitch(LiveKey.Folder(1L), "News", second))
        assertEquals(LiveKey.All, folderAfterSwitch(LiveKey.Folder(2L), "Kids", second))
        assertEquals(LiveKey.All, folderAfterSwitch(LiveKey.Folder(3L), null, second))
    }

    @Test
    fun aFolderStillOnScreenAndTheFixedOnesStay() {
        val both = listOf(1L to "News", 11L to "News")
        assertEquals(LiveKey.Folder(11L), folderAfterSwitch(LiveKey.Folder(11L), "News", both))
        assertEquals(LiveKey.Favorites, folderAfterSwitch(LiveKey.Favorites, null, both))
        assertEquals(LiveKey.Custom("mine"), folderAfterSwitch(LiveKey.Custom("mine"), null, both))
    }
}
