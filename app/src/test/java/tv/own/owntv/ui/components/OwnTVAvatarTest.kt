package tv.own.owntv.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.theme.DevicePerf

/** The avatar moves once and stands: the menu holds it on every screen, so a looping one redraws them all. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnTVAvatarTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun full() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        screen.mainClock.autoAdvance = false
    }

    @After
    fun back() = DevicePerf.pick(DevicePerf.Look.AUTO)

    @Test
    fun `the avatar moves once and stands`() {
        screen.setContent { OwnTVAvatar(avatarId = 0, modifier = Modifier.fillMaxSize()) }
        val empty = picture()
        var first = empty
        repeat(TRIES) {
            if (!first.contentEquals(empty)) return@repeat
            Thread.sleep(WAIT_MS)
            screen.mainClock.advanceTimeByFrame()
            first = picture()
        }
        assertFalse("the person is drawn", first.contentEquals(empty))
        val moved = (1..LOOKS).any {
            screen.mainClock.advanceTimeBy(STEP_MS)
            !picture().contentEquals(first)
        }
        assertTrue("it moves", moved)
        screen.mainClock.advanceTimeBy(LONG_MS)
        val last = picture()
        repeat(LOOKS) {
            screen.mainClock.advanceTimeBy(STEP_MS)
            assertArrayEquals("it stands", last, picture())
        }
    }

    private fun picture(): IntArray {
        screen.waitForIdle()
        return screen.runOnUiThread {
            val view = screen.activity.findViewById<View>(android.R.id.content)
            val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(shot))
            IntArray(view.width * view.height).also { shot.getPixels(it, 0, view.width, 0, 0, view.width, view.height) }
        }
    }

    private companion object {
        const val TRIES = 200
        const val WAIT_MS = 50L
        const val STEP_MS = 230L
        const val LOOKS = 6
        const val LONG_MS = 60_000L
    }
}
