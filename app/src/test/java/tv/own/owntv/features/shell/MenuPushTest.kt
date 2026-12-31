package tv.own.owntv.features.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.theme.MotionPrefs

/** The open menu moves the screen as a layer: what asks for the shift is not made anew on every frame. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class MenuPushTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var target by mutableStateOf(0.dp)
    private var made = 0
    private val drawn = mutableListOf<Dp>()

    private fun open() {
        screen.mainClock.autoAdvance = false
        screen.setContent {
            val push = rememberMenuPush(target)
            SideEffect { made++ }
            Box(Modifier.fillMaxSize().pushedFromStart { push().also(drawn::add) })
        }
        screen.mainClock.advanceTimeBy(500)
        screen.waitForIdle()
        made = 0
        drawn.clear()
        screen.runOnUiThread { target = 84.dp }
    }

    private fun frames(count: Int) = repeat(count) {
        screen.mainClock.advanceTimeByFrame()
        screen.waitForIdle()
    }

    @After
    fun back() {
        MotionPrefs.animationsOn = true
    }

    @Test
    fun `the way of the menu is drawn, not composed`() {
        open()
        frames(40)
        assertEquals("ends in its place", 84.dp, drawn.last())
        assertTrue("on its way: $drawn", drawn.count { it > 0.dp && it < 84.dp } > 5)
        assertTrue("composed $made times", made <= 2)
    }

    @Test
    fun `with animations off the screen is moved at once`() {
        MotionPrefs.animationsOn = false
        open()
        frames(2)
        assertEquals(listOf(84.dp), drawn.distinct())
    }
}
