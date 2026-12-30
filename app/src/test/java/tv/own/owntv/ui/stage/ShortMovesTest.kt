package tv.own.owntv.ui.stage

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.features.kino.RowOnTop
import tv.own.owntv.features.title.Pointer
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.mpx

/** What moves is short, only drawn anew, and stands at once where the viewer wants no motion. */
@OptIn(ExperimentalFoundationApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShortMovesTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private var isHeld by mutableStateOf(false)
    private var made = 0

    @After
    fun moveAgain() {
        MotionPrefs.animationsOn = true
    }

    private fun showCard() {
        screen.mainClock.autoAdvance = false
        screen.setContent {
            Stage {
                Box(Modifier.fillMaxSize().background(Page)) {
                    made++
                    val frame = Modifier.cardFrame(Ring, Page, 4.mpx, POSTER_GAP.mpx, POSTER_FRAME.mpx)
                    Box(Modifier.padding(100.mpx).then(if (isHeld) frame else Modifier).size(200.mpx, 300.mpx).background(Art))
                }
            }
        }
        screen.mainClock.advanceTimeByFrame()
        screen.runOnIdle { isHeld = true }
        screen.mainClock.advanceTimeByFrame()
    }

    private fun out(by: Int): Int = screen.drawn().getPixel(LEFT - by, MIDDLE)

    @Test
    fun `the frame is seen at once and in a tenth of a second stands in its place`() {
        showCard()
        val composed = made
        // It begins at the edge of the picture, already seen.
        assertTrue("the frame is there: ${Integer.toHexString(out(2))}", far(out(2), Page))
        screen.mainClock.advanceTimeBy(FRAME_MS + 40L)
        screen.drawn().run {
            isAt(LEFT - 2, MIDDLE, Page, "the gap")
            for (by in 5..6) isAt(LEFT - by, MIDDLE, Ring, "the frame")
            isAt(LEFT - 9, MIDDLE, Page, "nothing beyond")
        }
        assertEquals("nothing is composed for it", composed, made)
    }

    @Test
    fun `without motion the frame is in its place from the first`() {
        MotionPrefs.animationsOn = false
        showCard()
        screen.drawn().run {
            isAt(LEFT - 2, MIDDLE, Page, "the gap")
            for (by in 5..6) isAt(LEFT - by, MIDDLE, Ring, "the frame")
        }
    }

    @Test
    fun `a row glides a step and jumps where nothing moves`() {
        val rules = listOf(AlongRow(0f, 0f), RowOnTop(0f, Pointer()))
        @Suppress("DEPRECATION")
        for (rule in rules) assertTrue(rule.scrollAnimationSpec is SpringSpec)
        MotionPrefs.animationsOn = false
        @Suppress("DEPRECATION")
        for (rule in rules) assertTrue(rule.scrollAnimationSpec is SnapSpec)
    }

    @Test
    fun `a page comes up to its place and stays there`() {
        screen.mainClock.autoAdvance = false
        screen.setContent {
            Stage {
                Box(Modifier.fillMaxSize().background(Page)) {
                    Box(Modifier.fillMaxSize().arrives()) {
                        Box(Modifier.size(300.mpx, 100.mpx).background(Art))
                    }
                }
            }
        }
        screen.mainClock.advanceTimeByFrame()
        assertTrue("it starts lower", far(screen.drawn().getPixel(100, 2), Art))
        screen.mainClock.advanceTimeBy(ARRIVE_MS + 60L)
        screen.drawn().run {
            isAt(100, 2, Art, "the page in its place")
            isAt(100, 104, Page, "and no lower")
        }
    }

    private fun far(seen: Int, from: Color) =
        Color(seen).let { maxOf(abs(it.red - from.red), abs(it.green - from.green), abs(it.blue - from.blue)) } > 0.1f

    private companion object {
        val Art = Color(0xFF3366CC)
        val Ring = Color(0xFFFFB000)
        val Page = Color(0xFF232629)
        const val LEFT = 100
        const val MIDDLE = 250
    }
}
