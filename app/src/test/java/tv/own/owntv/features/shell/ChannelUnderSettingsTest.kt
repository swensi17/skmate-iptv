package tv.own.owntv.features.shell

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.theme.DevicePerf

/** The channel under Settings: it plays or stops by the look, and it is never drawn. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChannelUnderSettingsTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @After
    fun back() = DevicePerf.pick(DevicePerf.Look.AUTO)

    @Test
    fun `on its own screen the channel always plays`() {
        assertTrue(channelPlays(here = true, light = false))
        assertTrue(channelPlays(here = true, light = true))
    }

    @Test
    fun `under Settings it is heard with the full look and stops with the light one`() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        assertTrue(channelPlays(here = false))
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        assertFalse(channelPlays(here = false))
    }

    @Test
    fun `under Settings the screen stays alive and is not drawn`() {
        var here by mutableStateOf(true)
        var left = 0
        screen.setContent {
            Box(Modifier.fillMaxSize().drawnWhile(here)) {
                DisposableEffect(Unit) { onDispose { left++ } }
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Red) })
            }
        }
        assertEquals(Color.Red.toArgb(), middle())
        screen.runOnUiThread { here = false }
        assertTrue("still drawn", middle() != Color.Red.toArgb())
        assertEquals("taken down", 0, left)
        screen.runOnUiThread { here = true }
        assertEquals(Color.Red.toArgb(), middle())
    }

    @Test
    fun `the picture that plays under Settings is asked for its frames and stays out of sight`() {
        var plays by mutableStateOf(true)
        var drawn = 0
        screen.setContent {
            Box(Modifier.fillMaxSize().drawnWhile(seen = false, plays = plays)) {
                Box(Modifier.fillMaxSize().drawBehind { drawn++; drawRect(Color.Red) })
            }
        }
        assertTrue("shows", middle() != Color.Red.toArgb())
        assertTrue("the decoder waits for a picture nobody draws", drawn > 0)
        screen.runOnUiThread { plays = false }
        middle()
        val before = drawn
        middle()
        assertEquals("a stopped channel is not drawn", before, drawn)
    }

    private fun middle(): Int {
        screen.waitForIdle()
        return screen.runOnUiThread {
            val view = screen.activity.findViewById<View>(android.R.id.content)
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(picture))
            picture.getPixel(view.width / 2, view.height / 2)
        }
    }
}
