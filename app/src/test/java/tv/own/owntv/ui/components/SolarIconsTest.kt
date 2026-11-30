package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SolarIconsTest {

    // A mark with nothing to draw would be an empty square on screen.
    @Test
    fun everyIconHasSomethingToDraw() = assertEquals(
        emptyList<OwnTVIcon>(),
        OwnTVIcon.entries.filter { icon -> solarShapes(icon).none { it.d.startsWith("M") && (it.full || it.line > 0f) } },
    )
}
