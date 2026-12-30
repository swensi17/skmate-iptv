package tv.own.owntv.ui.stage

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.theme.LocalStageAccentOverride
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageAccent
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx

/** The cursor on a card: a frame round the picture, which stays as large as it was, and nothing beyond the frame. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlatCardTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val card = FocusRequester()
    private var art = Rect.Zero

    private fun open(palette: StagePalette, content: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        screen.setContent {
            CompositionLocalProvider(
                LocalStagePalette provides palette,
                LocalStageAccentOverride provides StageAccent(Ring, Color.White, Ring),
            ) { Stage { Box(Modifier.fillMaxSize().background(palette.page)) { content() } } }
        }
        screen.waitForIdle()
    }

    @Composable
    private fun Picture() = Box(Modifier.fillMaxSize().background(Art).onGloballyPositioned { art = it.boundsInRoot() })

    private fun check(palette: StagePalette) {
        val still = art
        assertEquals(Rect(LEFT, TOP, LEFT + WIDE, TOP + TALL), still)
        val middle = (TOP + TALL / 2).toInt()
        val left = LEFT.toInt()
        screen.drawn().run {
            isAt(left + 1, middle, Art, "the picture")
            for (out in 1..OUT) isAt(left - out, middle, palette.page, "nothing round it")
        }
        assertTrue("the cursor comes to it", screen.runOnIdle { card.requestFocus() })
        screen.waitForIdle()
        screen.onNode(isFocused()).assertExists()
        assertEquals("it does not grow", still, art)
        screen.drawn().run {
            isAt(left + 1, middle, Art, "the picture")
            println((0..12).joinToString { Integer.toHexString(getPixel(left - it, middle)) })
            for (out in listOf(2, 3)) isAt(left - out, middle, palette.page, "the gap")
            for (out in 5..6) isAt(left - out, middle, Ring, "the frame")
            for (out in FRAME_END..OUT) isAt(left - out, middle, palette.page, "no glow")
            // Below it as well, where a shadow fell furthest.
            isAt((LEFT + WIDE / 2).toInt(), (TOP + TALL).toInt() + FRAME_END + 1, palette.page, "no shadow")
        }
    }

    @Test
    fun `a poster in the dark theme`() {
        open(StagePalette.Dark) { StagePoster("", {}, WIDE.mpx, TALL.mpx, at()) { Picture() } }
        check(StagePalette.Dark)
    }

    @Test
    fun `a poster in the light theme`() {
        open(StagePalette.Light) { StagePoster("", {}, WIDE.mpx, TALL.mpx, at()) { Picture() } }
        check(StagePalette.Light)
    }

    @Test
    fun `an episode on the black page`() {
        open(StagePalette.Oled) {
            StageEpisode("", null, "", false, null, {}, WIDE.mpx, TALL.mpx, at()) { Picture() }
        }
        check(StagePalette.Oled)
    }

    @Test
    fun `a tile of the media library`() {
        open(StagePalette.Dark) {
            StageSurface({}, FocusCorner, at().size(WIDE.mpx, TALL.mpx), StageFocus.POSTER) { Picture() }
        }
        check(StagePalette.Dark)
    }

    private fun at() = Modifier.padding(start = LEFT.mpx, top = TOP.mpx).focusRequester(card)

    private companion object {
        val Art = Color(0xFF3366CC)
        val Ring = Color(0xFFFFB000)
        const val LEFT = 100f
        const val TOP = 100f
        const val WIDE = 196f
        const val TALL = 294f
        const val FRAME_END = 9
        const val OUT = 40
    }
}
