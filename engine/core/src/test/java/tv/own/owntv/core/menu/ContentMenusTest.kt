package tv.own.owntv.core.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import tv.own.owntv.core.model.ContentMenu

/** A menu order saved by an older version, here or in a backup, keeps working. */
class ContentMenusTest {

    @Test
    fun `an order that names an action the menus no longer have keeps the rest in place`() {
        for (menu in listOf(ContentMenu.MOVIE, ContentMenu.SERIES, ContentMenu.EPISODE)) {
            val shipped = catalogue(menu).map { it.key }
            assertFalse("download" in shipped)
            val saved = listOf("download") + shipped.reversed()
            assertEquals(shipped.reversed(), applyMenuOrder(shipped, saved) { it })
        }
    }

    @Test
    fun `moving a channel stands beside the favourites, not at the foot of the menu`() {
        val shipped = catalogue(ContentMenu.LIVE).map { it.key }
        assertEquals(listOf("favourite", "move", "move_to_category"), shipped.dropWhile { it != "favourite" }.take(3))
    }

    @Test
    fun `the recordings list joins the end of an order saved before it existed`() {
        val shipped = catalogue(ContentMenu.LIVE).map { it.key }
        val saved = shipped - "recordings"
        assertEquals(saved + "recordings", applyMenuOrder(shipped, saved) { it })
    }
}
