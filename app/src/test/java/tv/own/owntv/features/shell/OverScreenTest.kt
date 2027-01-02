package tv.own.owntv.features.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.shell.components.TvBoxPanels

/** The menu and the categories open over a screen that neither moves nor takes what is pressed on them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OverScreenTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var pressedUnder = 0
    private var closed = 0

    @Before
    fun open() {
        screen.setContent {
            Box(
                Modifier.fillMaxSize().testTag(LIST).pointerInput(Unit) { detectTapGestures { pressedUnder++ } },
            )
            TapBeside { closed++ }
            Box(
                Modifier.width(100.dp).fillMaxHeight().testTag(PANEL)
                    .panelEndLine(Color.White).keepsTaps(),
            )
        }
    }

    @After
    fun back() {
        TvBoxPanels.menuWidth = 0.dp
    }

    private fun tapAt(x: Int) = screen.onRoot().performTouchInput { click(Offset(x.dp.toPx(), 40.dp.toPx())) }

    @Test
    fun `a tap beside the panel closes it and presses nothing`() {
        tapAt(200)
        assertEquals(1, closed)
        assertEquals(0, pressedUnder)
    }

    @Test
    fun `a tap on the panel stays on it`() {
        tapAt(50)
        assertEquals(0, closed)
        assertEquals(0, pressedUnder)
    }

    @Test
    fun `the open menu moves neither the panel nor the screen`() {
        screen.mainClock.autoAdvance = false
        screen.runOnUiThread { TvBoxPanels.menuWidth = 84.dp }
        repeat(2) { screen.mainClock.advanceTimeByFrame() }
        screen.onNodeWithTag(PANEL).assertLeftPositionInRootIsEqualTo(0.dp)
        screen.onNodeWithTag(LIST).assertLeftPositionInRootIsEqualTo(0.dp)
    }

    @Test
    fun `the categories reach the end of the list and never a pixel short`() {
        with(Density(1f)) {
            assertEquals(946.dp, categoriesWidth(28.dp, 918.dp))
            assertEquals(515.dp, categoriesWidth(28.dp, 486.4.dp))
            assertEquals("a rounding error is not a pixel", 946.dp, categoriesWidth(28.dp, 918.001.dp))
        }
        with(Density(1.5f)) { assertEquals(100.dp, categoriesWidth(20.dp, 79.6.dp)) }
    }

    @Test
    fun `the menu over the channels brings the categories where there are any`() {
        assertTrue(categoriesShown(isOpen = true, isMenuOpen = false, hasPanel = true))
        assertTrue(categoriesShown(isOpen = false, isMenuOpen = true, hasPanel = true))
        assertFalse(categoriesShown(isOpen = false, isMenuOpen = false, hasPanel = true))
        assertFalse("a list of its own column", categoriesShown(isOpen = false, isMenuOpen = true, hasPanel = false))
    }

    @Test
    fun `the categories stay only with the cursor in them or beside them in the menu`() {
        fun stays(
            isInside: Boolean = false,
            isInMenu: Boolean = false,
            isInWindow: Boolean = false,
            isByHand: Boolean = false,
        ) = panelCursor(isInside, isInMenu, isInWindow, isByHand).keepsOpen
        assertFalse("in the list, the buttons, the programme or nowhere", stays())
        assertTrue(stays(isInside = true))
        assertTrue(stays(isInMenu = true))
        assertTrue("the menu of a held OK over a category", stays(isInWindow = true))
        assertTrue("a finger and a mouse have no cursor", stays(isByHand = true))
    }

    @Test
    fun `the menu leaves as one solid strip`() {
        assertEquals(1f, railAlpha(hidden = true, at = -0.5f, fades = false))
        assertEquals(0f, railAlpha(hidden = true, at = -1f, fades = false))
        assertEquals(0.5f, railAlpha(hidden = true, at = -0.5f, fades = true))
        assertEquals(1f, railAlpha(hidden = false, at = -1f, fades = true))
    }

    private companion object {
        const val LIST = "list"
        const val PANEL = "panel"
    }
}
