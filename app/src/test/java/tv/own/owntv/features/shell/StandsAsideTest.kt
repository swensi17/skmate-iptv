package tv.own.owntv.features.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs

/** The menu opens beside the media library, the guide and the search, not over their headings. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StandsAsideTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var menu by mutableStateOf(0.dp)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var placed = 0

    @Before
    fun open() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        MotionPrefs.animationsOn = true
        screen.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(Modifier.fillMaxSize().standsAside(menu)) {
                    Box(Modifier.fillMaxSize().testTag(PAGE).onPlaced { placed++ })
                }
            }
        }
        screen.waitForIdle()
    }

    @After
    fun back() {
        DevicePerf.pick(DevicePerf.Look.AUTO)
        MotionPrefs.animationsOn = true
    }

    private fun left() = screen.onNodeWithTag(PAGE).fetchSemanticsNode().positionInRoot.x

    private fun openMenu() {
        screen.mainClock.autoAdvance = false
        screen.runOnUiThread {
            menu = MENU
            Snapshot.sendApplyNotifications()
        }
        repeat(2) { screen.mainClock.advanceTimeByFrame() }
    }

    @Test
    fun `the screen makes room for the menu and comes back`() {
        menu = MENU
        screen.onNodeWithTag(PAGE).assertLeftPositionInRootIsEqualTo(MENU)
        menu = 0.dp
        screen.onNodeWithTag(PAGE).assertLeftPositionInRootIsEqualTo(0.dp)
    }

    @Test
    fun `read from the right it moves the other way`() {
        direction = LayoutDirection.Rtl
        menu = MENU
        screen.onNodeWithTag(PAGE).assertLeftPositionInRootIsEqualTo(-MENU)
    }

    @Test
    fun `on the way it is not laid out again`() {
        openMenu()
        val before = placed
        repeat(4) { screen.mainClock.advanceTimeByFrame() }
        val end = with(screen.density) { MENU.toPx() }
        assertTrue("on the way, at ${left()}", left() > 0f && left() < end)
        assertEquals(before, placed)
    }

    @Test
    fun `a weak device moves it once`() {
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        openMenu()
        assertEquals(with(screen.density) { MENU.toPx() }, left(), 0.5f)
    }

    @Test
    fun `without animations it is there at once`() {
        MotionPrefs.animationsOn = false
        openMenu()
        assertEquals(with(screen.density) { MENU.toPx() }, left(), 0.5f)
    }

    private companion object {
        const val PAGE = "page"
        val MENU = 84.dp
    }
}
