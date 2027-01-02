package tv.own.owntv.features.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An open panel waits for the cursor on a slow box, and never stays without it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PanelCursorTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var isOpen by mutableStateOf(false)
    private var cursor by mutableStateOf(PanelCursor.AWAY)
    private var isMenuOpen by mutableStateOf(false)
    private var asked = 0

    /** The panel has nothing to put the cursor on until it was asked this many times. */
    private var readyAt = 1

    @Before
    fun show() {
        screen.mainClock.autoAdvance = false
        screen.setContent {
            PanelFollowsCursor(
                isOpen, { cursor },
                onEnter = { if (++asked >= readyAt) cursor = PanelCursor.INSIDE },
                onLeft = { isOpen = false },
            )
            MenuFollowsCursor(isMenuOpen, { cursor == PanelCursor.AWAY }, onLeft = { isMenuOpen = false })
        }
    }

    @Test
    fun `a slow box gets the cursor into the panel later`() {
        readyAt = 12
        open()
        frames(20)
        assertEquals(PanelCursor.INSIDE, cursor)
        assertEquals("not asked again once it is there", 12, asked)
        frames(LAND_FRAMES * 2)
        assertTrue(isOpen)
    }

    @Test
    fun `a panel the cursor never reached closes`() {
        readyAt = Int.MAX_VALUE
        open()
        frames(LAND_FRAMES / 2)
        assertTrue("still on its way", isOpen)
        frames(LAND_FRAMES)
        assertFalse(isOpen)
    }

    @Test
    fun `it closes after the cursor has gone and nobody is pulled back`() {
        open()
        frames(5)
        change { cursor = PanelCursor.IN_MENU }
        frames(LAND_FRAMES * 2)
        assertTrue("the menu is beside it", isOpen)
        change { cursor = PanelCursor.AWAY }
        frames(3)
        change { cursor = PanelCursor.INSIDE }
        frames(LAND_FRAMES * 2)
        assertTrue("nowhere for a moment", isOpen)
        change { cursor = PanelCursor.AWAY }
        frames(LAND_FRAMES + 5)
        assertFalse(isOpen)
        assertEquals(1, asked)
    }

    @Test
    fun `a panel opened by a finger stays until it is closed`() {
        cursor = PanelCursor.NONE
        readyAt = Int.MAX_VALUE
        open()
        frames(LAND_FRAMES * 3)
        assertTrue(isOpen)
    }

    @Test
    fun `a menu left behind closes too`() {
        cursor = PanelCursor.IN_MENU
        change { isMenuOpen = true }
        frames(LAND_FRAMES * 2)
        assertTrue(isMenuOpen)
        change { cursor = PanelCursor.AWAY }
        frames(LAND_FRAMES + 5)
        assertFalse(isMenuOpen)
    }

    private fun open() = change { isOpen = true }

    private fun change(what: () -> Unit) = screen.runOnUiThread {
        what()
        Snapshot.sendApplyNotifications()
    }

    private fun frames(count: Int) = repeat(count) {
        screen.runOnUiThread { Snapshot.sendApplyNotifications() }
        screen.mainClock.advanceTimeByFrame()
    }
}
