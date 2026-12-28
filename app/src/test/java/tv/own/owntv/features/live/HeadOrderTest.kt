package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** Several playlists stand in the category list as lines, the groups of the open one under it. */
class HeadOrderTest {
    @Test
    fun `one playlist needs no lines`() {
        assertEquals(HeadOrder(emptyList(), emptyList()), headOrder(emptyList(), ALL_PLAYLISTS))
        assertEquals(HeadOrder(emptyList(), emptyList()), headOrder(listOf(7L), 7L))
    }

    @Test
    fun `the open playlist is the last line over the groups`() {
        assertEquals(HeadOrder(listOf(7L), listOf(8L, 9L, ALL_PLAYLISTS)), headOrder(listOf(7L, 8L, 9L), 7L))
        assertEquals(HeadOrder(listOf(7L, 8L), listOf(9L, ALL_PLAYLISTS)), headOrder(listOf(7L, 8L, 9L), 8L))
    }

    @Test
    fun `all together keep every playlist in sight over their groups`() {
        val all = HeadOrder(listOf(7L, 8L, ALL_PLAYLISTS), emptyList())
        assertEquals(all, headOrder(listOf(7L, 8L), ALL_PLAYLISTS))
        assertEquals("the chosen one is switched off", all, headOrder(listOf(7L, 8L), 5L))
    }
}
