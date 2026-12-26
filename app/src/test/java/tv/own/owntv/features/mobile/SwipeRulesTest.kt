package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.kit.SwipeRules

class SwipeRulesTest {
    private fun turn(moved: Float, velocity: Float = 0f) = SwipeRules.turn(moved, velocity, reach = 100f, flick = 1000f)

    @Test fun `far enough turns either way, less goes back`() {
        assertEquals(1, turn(120f))
        assertEquals(-1, turn(-120f))
        assertEquals(0, turn(80f))
        assertEquals("nothing measured yet", 0, SwipeRules.turn(80f, 2000f, reach = 0f, flick = 1000f))
    }

    @Test fun `a flick turns early and a flick back never does`() {
        assertEquals(1, turn(30f, 1500f))
        assertEquals(-1, turn(-30f, -1500f))
        assertEquals("a tremble", 0, turn(5f, 1500f))
        assertEquals(0, turn(150f, -1500f))
    }

    @Test fun `with nothing beside it the page only gives a little`() {
        assertEquals(50f, SwipeRules.follow(50f, open = true), 0f)
        assertTrue(SwipeRules.follow(50f, open = false) < 10f)
    }

    @Test fun `the tab under the finger is mirrored with the bar`() {
        assertEquals(0, tabUnder(10f, 400, 4, rtl = false))
        assertEquals(3, tabUnder(390f, 400, 4, rtl = false))
        assertEquals(3, tabUnder(10f, 400, 4, rtl = true))
        assertEquals("past the edge", 3, tabUnder(900f, 400, 4, rtl = false))
        assertEquals("not measured yet", 0, tabUnder(10f, 0, 4, rtl = false))
    }
}
