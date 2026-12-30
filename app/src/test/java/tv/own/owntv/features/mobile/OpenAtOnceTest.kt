package tv.own.owntv.features.mobile

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.SlideMotion
import tv.own.owntv.features.mobile.kit.rememberSlideMotion
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette

/** In the light look a button opens and closes at once, while a page still goes along with the finger. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpenAtOnceTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private lateinit var motion: SlideMotion
    private var isGone = false

    @After
    fun strongAgain() = lookOf(screen.activity, isLight = false)

    /** Opens a page and answers how much of it was still away in its first frame. */
    private fun open(isLight: Boolean): Float {
        lookOf(screen.activity, isLight)
        screen.mainClock.autoAdvance = false
        var first = -1f
        screen.setContent {
            motion = rememberSlideMotion(enters = true) { isGone = true }
            if (first < 0f) first = motion.share
        }
        screen.mainClock.advanceTimeBy(1_000)
        screen.runOnUiThread { motion.measured(WIDE) }
        return first
    }

    private fun framesToGo(): Int {
        var frames = 0
        while (frames < MOST && !isGone) {
            screen.mainClock.advanceTimeByFrame()
            frames++
        }
        return frames
    }

    @Test
    fun `the light look puts a page in its place from the first frame`() {
        assertEquals(0f, open(isLight = true), 0f)
        screen.runOnUiThread { motion.leave() }
        val frames = framesToGo()
        assertTrue("$frames frames", frames <= FEW)
    }

    @Test
    fun `the full look slides it in and out`() {
        assertEquals(1f, open(isLight = false), 0f)
        screen.runOnUiThread { motion.leave() }
        val frames = framesToGo()
        assertTrue("$frames frames", frames > FEW)
    }

    @Test
    fun `a page let go by a finger slides on in the light look too`() {
        open(isLight = true)
        screen.runOnUiThread {
            motion.grab()
            motion.drag(WIDE / 2f)
            assertEquals(0.5f, motion.share, 0.01f)
            motion.letGo(0f)
        }
        val frames = framesToGo()
        assertTrue("$frames frames", frames in FEW + 1 until MOST)
    }

    @Test
    fun `a touch beside a sheet closes it though nothing is dimmed`() {
        lookOf(screen.activity, isLight = true)
        screen.setContent { MobileSheet("Sort", { isGone = true }) { Box(Modifier.size(80.dp)) } }
        screen.onNodeWithText("Sort").assertExists()
        screen.onNode(isDialog()).performTouchInput { click(Offset(width / 2f, 4f)) }
        screen.waitForIdle()
        assertTrue(isGone)
    }

    @Test
    fun `a panel throws no shadow around it`() {
        screen.setContent {
            CompositionLocalProvider(LocalStagePalette provides StagePalette.Light) {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    Box(Modifier.offset(40.dp, 40.dp).size(100.dp).mobilePanel())
                }
            }
        }
        screen.waitForIdle()
        val root = screen.activity.findViewById<View>(android.R.id.content)
        val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        screen.runOnUiThread { root.draw(Canvas(picture)) }
        val at = { x: Int, y: Int -> with(screen.density) { picture.getPixel(x.dp.roundToPx(), y.dp.roundToPx()) } }
        assertEquals("under it", android.graphics.Color.WHITE, at(90, 143))
        assertEquals("beside it", android.graphics.Color.WHITE, at(143, 90))
    }

    private companion object {
        const val WIDE = 400
        const val MOST = 60
        const val FEW = 4
    }
}
