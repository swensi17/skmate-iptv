package tv.own.owntv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.ui.stage.usualFrame

class FocusFrameTest {

    @Test
    fun nothingChosenLeavesTheAppsOwnFocus() {
        assertNull(focusFrame("", USUAL_FOCUS_WIDTH))
        assertNull(focusFrame("not a colour", USUAL_FOCUS_WIDTH))
    }

    @Test
    fun aChosenColourIsTheFramesColour() {
        val frame = focusFrame("#F5B400", USUAL_FOCUS_WIDTH)!!
        assertEquals(Color(0xFFF5B400), frame.color)
        assertEquals(2.dp, frame.width)
    }

    @Test
    fun aChosenWidthAloneIsEnough() {
        FocusBorderWidthChoices.filter { it != USUAL_FOCUS_WIDTH }.forEach { width ->
            val frame = focusFrame("", width)!!
            assertNull(frame.color)
            assertEquals(width.dp, frame.width)
        }
    }

    @Test
    fun aGreyAccentGivesAFrameThatShowsOnTheGreyBar() {
        assertEquals(StagePalette.Light.text, usualFrame(Color.White))
        assertEquals(Color(0xFFF5B400), usualFrame(Color(0xFFF5B400)))
    }
}
