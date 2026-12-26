package tv.own.owntv.features.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey

/** «Переместить» stands where moving works, on the channels screen and in the list over the picture (#5211). */
class ChannelOrderTest {
    @Test
    fun `favourites and categories are put in order by hand`() {
        val lists = listOf(LiveKey.Favorites, LiveKey.Folder(1), LiveKey.Custom("a"))
        lists.forEach { assertTrue("$it", it.keepsOwnOrder()) }
    }

    @Test
    fun `a list without an order of its own does not offer it`() {
        listOf(LiveKey.All, LiveKey.History, LiveKey.Catchup, null).forEach { assertFalse("$it", it.keepsOwnOrder()) }
    }

    @Test
    fun `from all channels one is still put into a category`() {
        assertTrue(LiveKey.All.leadsToCategory())
        assertFalse(LiveKey.History.leadsToCategory())
    }
}
