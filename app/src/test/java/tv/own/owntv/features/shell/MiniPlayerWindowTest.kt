package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.player.MiniPlayerPosition
import tv.own.owntv.core.player.MiniPlayerSize

class MiniPlayerWindowTest {
    private fun room(left: Int = 0, right: Int = 0) = MiniPlayerRoom(1920, 1080, 48, left, right)

    @Test fun withoutPanelsItSitsInItsCorner() {
        assertEquals(
            MiniPlayerWindow(1920 - 48 - 456, 48, 456, 257),
            miniPlayerWindow(room(), 25, MiniPlayerPosition.TOP_RIGHT),
        )
        assertEquals(48, miniPlayerWindow(room(), 25, MiniPlayerPosition.BOTTOM_LEFT).left)
    }

    @Test fun theSettingsSheetIsNeverCovered() = eachWindow(right = 712)

    @Test fun theMenuAndTheListsAreNeverCovered() = eachWindow(left = 160 + 500)

    @Test fun panelsOnBothSidesAreNeverCovered() = eachWindow(left = 160, right = 1230)

    @Test fun withNoRoomItLeavesTheScreen() {
        val at = miniPlayerWindow(room(right = 1920), 25, MiniPlayerPosition.TOP_RIGHT)
        assertFalse(at.shown)
        assertEquals(1920, at.left)
    }

    private fun eachWindow(left: Int = 0, right: Int = 0) {
        for (position in MiniPlayerPosition.entries) {
            for (percent in MiniPlayerSize.MIN..MiniPlayerSize.MAX step MiniPlayerSize.STEP) {
                val at = miniPlayerWindow(room(left, right), percent, position)
                assertTrue("$position $percent", at.shown)
                assertTrue("$position $percent $at", at.left >= left && at.left + at.width <= 1920 - right)
                assertTrue("$position $percent $at", at.top >= 0 && at.top + at.height <= 1080)
            }
        }
    }
}
