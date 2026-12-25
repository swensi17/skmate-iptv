package tv.own.owntv.features.shell

import java.io.File
import kotlin.math.abs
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

    /** Opening Settings threw the picture from its corner into the middle of the page (4909, 4922). */
    @Test fun settingsDoNotSendItAcrossTheScreen() {
        val at = miniPlayerWindow(room(right = 712), 25, MiniPlayerPosition.TOP_RIGHT)
        assertFalse("$at", at.shown)
        val left = miniPlayerWindow(room(right = 712), 25, MiniPlayerPosition.TOP_LEFT)
        assertEquals("a corner the panel leaves free stays", 48, left.left)
        assertTrue(left.shown)
    }

    @Test fun besideTheNarrowMenuItOnlyStepsAside() {
        val at = miniPlayerWindow(room(left = 160), 25, MiniPlayerPosition.BOTTOM_LEFT)
        assertTrue(at.shown)
        assertEquals(208, at.left)
    }

    /** A page or a scrim over the whole screen says so, or the picture lies over its first fields. */
    @Test fun everyPageOverTheScreenHidesIt() {
        val aside = setOf("StagePopup.kt", "ProfileGate.kt", "SetupWizard.kt", "PhoneWelcomeScreen.kt")
        val cover = Regex(
            """fillMaxSize\(\)\s*\.background\((StageColors\.Scrim|palette\.page|tv\.own\.\S*LocalStagePalette)""",
        )
        val found = File("src/main/java/tv/own/owntv").walk()
            .filter { it.extension == "kt" && it.name !in aside }
            .filter { cover.containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }

    private fun eachWindow(left: Int = 0, right: Int = 0) {
        for (position in MiniPlayerPosition.entries) {
            for (percent in MiniPlayerSize.MIN..MiniPlayerSize.MAX step MiniPlayerSize.STEP) {
                val at = miniPlayerWindow(room(left, right), percent, position)
                assertTrue("$position $percent $at", at.top >= 0 && at.top + at.height <= 1080)
                if (!at.shown) continue
                assertTrue("$position $percent $at", at.left >= left && at.left + at.width <= 1920 - right)
                val chosen = miniPlayerWindow(room(), percent, position).left
                assertTrue("$position $percent $at", abs(at.left - chosen) <= 1920 / 8 + (left + right) / 2)
            }
        }
    }
}
