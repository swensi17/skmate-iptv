package tv.own.owntv.ui.stage

import org.junit.Assert.assertEquals
import org.junit.Test

class FitScaleTest {
    @Test fun `a page with room enough is left as it is`() {
        assertEquals(1f, fitScale(1080f, 860f), 0f)
        assertEquals(1f, fitScale(860f, 860f), 0f)
    }

    @Test fun `a short screen draws the page smaller, down to a readable size`() {
        assertEquals(0.75f, fitScale(645f, 860f), 0.001f)
        assertEquals(0.6f, fitScale(100f, 860f), 0f)
    }

    @Test fun `a screen not measured yet changes nothing`() {
        assertEquals(1f, fitScale(0f, 860f), 0f)
    }
}
