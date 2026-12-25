package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchPaneTest {
    /** Opening the search stopped the channel in the mini player, and a black window was left in the corner. */
    @Test
    fun `a channel in the mini player plays on over the search`() {
        assertEquals(SearchPane.LEAVE, SearchPane.of(onChannel = false, paneFree = false, previewSetting = true))
        assertEquals(SearchPane.GUIDE, SearchPane.of(onChannel = true, paneFree = false, previewSetting = true))
    }

    @Test
    fun `the picture of the pane follows the cursor`() {
        assertEquals(SearchPane.STOP, SearchPane.of(onChannel = false, paneFree = true, previewSetting = true))
        assertEquals(SearchPane.PLAY, SearchPane.of(onChannel = true, paneFree = true, previewSetting = true))
        assertEquals(SearchPane.GUIDE, SearchPane.of(onChannel = true, paneFree = true, previewSetting = false))
    }
}
