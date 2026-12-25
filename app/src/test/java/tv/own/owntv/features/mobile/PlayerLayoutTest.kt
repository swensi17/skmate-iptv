package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.features.mobile.player.PlayerLayout
import tv.own.owntv.features.mobile.player.playerLayout

class PlayerLayoutTest {
    private fun at(w: Int, h: Int, mini: Boolean = false, expanded: Boolean = false, pip: Boolean = false) =
        playerLayout(w.toFloat(), h.toFloat(), mini, expanded, pip)

    @Test fun `an upright phone keeps the list under the picture`() {
        assertEquals(PlayerLayout.PAGE, at(360, 740))
        assertEquals(PlayerLayout.FULL, at(360, 740, expanded = true))
        assertEquals(PlayerLayout.MINI, at(360, 740, mini = true))
    }

    @Test fun `a phone on its side shows the picture alone`() {
        assertEquals(PlayerLayout.FULL, at(740, 360))
        assertEquals(PlayerLayout.MINI, at(740, 360, mini = true))
    }

    @Test fun `a tablet on its side shows the list beside the picture`() {
        assertEquals(PlayerLayout.SIDE, at(1280, 800))
        assertEquals(PlayerLayout.PAGE, at(800, 1280))
        assertEquals("an unfolded phone is nearly square", PlayerLayout.PAGE, at(700, 680))
        assertEquals(PlayerLayout.FULL, at(1280, 800, expanded = true))
    }

    @Test fun `the system's small window holds only the picture`() {
        assertEquals(PlayerLayout.FULL, at(200, 112, mini = true, pip = true))
    }
}
