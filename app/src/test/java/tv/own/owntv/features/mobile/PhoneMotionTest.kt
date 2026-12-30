package tv.own.owntv.features.mobile

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import tv.own.owntv.features.mobile.kit.PageCover
import tv.own.owntv.features.mobile.kit.SlideMotion
import tv.own.owntv.features.mobile.kit.drawnUnless
import tv.own.owntv.features.mobile.kit.rememberSlideMotion
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StagePalette

/** Pages and sheets move on a weak phone too, shortly; a finger or a pick never waits for it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneMotionTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private lateinit var motion: SlideMotion
    private var isGone = false

    @After
    fun strongAgain() {
        MotionPrefs.isWeakBox = false
        MotionPrefs.animationsOn = true
        lookOf(isLight = false)
    }

    /** Opens a page and answers how much of it was still away in its first frame. */
    private fun open(): Float {
        screen.mainClock.autoAdvance = false
        var first = -1f
        screen.setContent {
            motion = rememberSlideMotion(enters = true) { isGone = true }
            if (first < 0f) first = motion.share
        }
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
    fun `a weak phone slides a page in and out shortly`() {
        MotionPrefs.isWeakBox = true
        assertEquals(1f, open(), 0f)
        screen.mainClock.advanceTimeBy(SHORT_MS)
        assertEquals(0f, motion.share, 0f)
        screen.runOnUiThread { motion.leave() }
        val frames = framesToGo()
        assertTrue("$frames frames", frames in FEW + 1..SHORT_FRAMES)
    }

    @Test
    fun `with the animations off a page is there at once`() {
        MotionPrefs.animationsOn = false
        assertEquals(0f, open(), 0f)
        screen.runOnUiThread { motion.leave() }
        val frames = framesToGo()
        assertTrue("$frames frames", frames <= FEW)
    }

    @Test
    fun `back takes a page that is still coming in`() {
        open()
        repeat(FEW) { screen.mainClock.advanceTimeByFrame() }
        val half = motion.share
        assertTrue("$half", half > 0f && half < 1f)
        screen.runOnUiThread { motion.leave() }
        var last = half
        while (!isGone) {
            screen.mainClock.advanceTimeByFrame()
            assertTrue("back from $last to ${motion.share}", isGone || motion.share >= last)
            last = motion.share
        }
    }

    @Test
    fun `a page stands where the finger is`() {
        MotionPrefs.isWeakBox = true
        open()
        screen.mainClock.advanceTimeBy(SHORT_MS)
        screen.runOnUiThread {
            motion.grab()
            motion.drag(WIDE / 2f)
            assertEquals(0.5f, motion.share, 0.01f)
        }
    }

    @Test
    fun `what is picked on a sheet is done at once`() {
        val order = mutableListOf<String>()
        var pick: () -> Unit = {}
        screen.setContent {
            MobileSheet("Sort", { order += "gone" }) { close ->
                pick = { close { order += "done" } }
                Box(Modifier.size(80.dp))
            }
        }
        screen.runOnIdle {
            pick()
            pick()
            assertEquals(listOf("gone", "done"), order)
        }
    }

    @Test
    fun `a page under a whole one is not drawn and comes back with the first move`() {
        val cover = PageCover()
        var away by mutableStateOf(0f)
        var drawn = 0
        screen.setContent {
            Box(Modifier.size(80.dp).drawnUnless { cover.isWhole }) { ComposeCanvas(Modifier.size(40.dp)) { drawn++ } }
        }
        val again = { change: () -> Unit ->
            screen.runOnIdle(change)
            screen.waitForIdle()
            val picture = Bitmap.createBitmap(WIDE, WIDE, Bitmap.Config.ARGB_8888)
            drawn = 0
            screen.runOnUiThread { screen.activity.findViewById<View>(android.R.id.content).draw(Canvas(picture)) }
            drawn
        }
        assertTrue("alone", again {} > 0)
        assertEquals("under a page", 0, again { cover.lies { away == 0f } })
        assertTrue("the page moves", again { away = 0.1f } > 0)
        assertTrue("the page is gone", again { away = 0f; cover.gone() } > 0)
    }

    @Test
    fun `a touch beside a sheet closes it though nothing is dimmed`() {
        lookOf(isLight = true)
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
        const val SHORT_MS = 200L
        const val SHORT_FRAMES = 14
    }
}
