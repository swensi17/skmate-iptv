package tv.own.owntv.features.shell.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** The picture beside the player's channel panel, in design pixels of a screen 1920 wide. */
class PanelPictureShiftTest {

    private fun pictureLeft(categories: Boolean) = LEFT + panelPictureShift(threeColumns = true, categories)

    @Test
    fun `the picture stands right by the list while the categories are open`() {
        val listEnd = CATEGORIES_WIDTH + LIST
        assertEquals(GAP, pictureLeft(categories = true) - listEnd)
    }

    @Test
    fun `the programme column keeps its room while the categories are closed`() {
        assertEquals(1184, pictureLeft(categories = false))
    }

    @Test
    fun `two columns never move the picture`() {
        assertEquals(0, panelPictureShift(threeColumns = false, categoriesOpen = true))
        assertEquals(0, panelPictureShift(threeColumns = false, categoriesOpen = false))
    }

    private companion object {
        const val LEFT = 540
        const val LIST = 500
        const val GAP = 62
    }
}
