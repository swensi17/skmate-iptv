package tv.own.owntv.features.shell.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** The picture beside the player's channel panel, in design pixels of a screen 1920 wide. */
class PanelPictureShiftTest {

    @Test
    fun `three columns leave the programme its room`() {
        assertEquals(1184, LEFT + panelPictureShift(threeColumns = true))
    }

    @Test
    fun `two columns never move the picture`() {
        assertEquals(0, panelPictureShift(threeColumns = false))
    }

    private companion object {
        const val LEFT = 540
    }
}
