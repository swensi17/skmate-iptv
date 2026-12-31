package tv.own.owntv.ui.stage

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.theme.ARRIVAL_MS
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.arrives

/** The bar under the chosen row and a page's content move for a moment, not under a held key; the light bar stands. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FocusBarTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun light() {
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        MotionPrefs.onInput()
        screen.mainClock.autoAdvance = false
    }

    @After
    fun back() {
        DevicePerf.pick(DevicePerf.Look.AUTO)
        MotionPrefs.onInput()
    }

    @Test
    fun `the bar opens and stands still`() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        bar()
        assertNotEquals("half open", red, pixel(EDGE))
        screen.mainClock.advanceTimeBy(FOCUS_BAR_MS + SPARE_MS)
        assertEquals(red, pixel(EDGE))
    }

    @Test
    fun `in the light look the bar is there at once`() {
        bar()
        assertEquals(red, pixel(EDGE))
    }

    @Test
    fun `under a held key the bar is there at once`() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        MotionPrefs.onInput(isHeld = true)
        bar()
        assertEquals(red, pixel(EDGE))
    }

    @Test
    fun `in a list that opens the bar is there with it`() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        screen.setContent {
            CompositionLocalProvider(LocalLitAhead provides true) {
                Box(Modifier.fillMaxSize()) { FocusBar(Color.Red) }
            }
        }
        assertEquals(red, pixel(EDGE))
    }

    @Test
    fun `the content of a page comes in and stays`() {
        page()
        assertNotEquals("on its way", red, pixel(EDGE))
        screen.mainClock.advanceTimeBy(ARRIVAL_MS + SPARE_MS)
        assertEquals(red, pixel(EDGE))
    }

    @Test
    fun `under a held key the page is there at once`() {
        MotionPrefs.onInput(isHeld = true)
        page()
        assertEquals(red, pixel(EDGE))
    }

    private fun bar() = screen.setContent { Box(Modifier.fillMaxSize()) { FocusBar(Color.Red) } }

    private fun page() = screen.setContent {
        Box(Modifier.fillMaxSize().arrives("page")) { Box(Modifier.fillMaxSize().background(Color.Red)) }
    }

    private val red = Color.Red.toArgb()

    private fun pixel(x: Int): Int {
        screen.waitForIdle()
        return screen.runOnUiThread {
            val view = screen.activity.findViewById<View>(android.R.id.content)
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(picture))
            picture.getPixel(x, view.height / 2)
        }
    }

    private companion object {
        const val EDGE = 1
        const val SPARE_MS = 100L
    }
}
