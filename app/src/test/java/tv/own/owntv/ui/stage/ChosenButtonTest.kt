package tv.own.owntv.ui.stage

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.theme.FocusFrame
import tv.own.owntv.ui.theme.LocalFocusFrame
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx

/** One colour of the chosen button in a theme, whatever window it is in, and the viewer's own frame over it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChosenButtonTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private var words = Color.Unspecified

    @After
    fun moveAgain() {
        MotionPrefs.animationsOn = true
    }

    private fun show(palette: StagePalette, frame: FocusFrame? = null) {
        MotionPrefs.animationsOn = false
        val focus = FocusRequester()
        screen.setContent {
            Stage {
                CompositionLocalProvider(LocalStagePalette provides palette, LocalFocusFrame provides frame) {
                    Box(Modifier.fillMaxSize().background(palette.page)) {
                        StageSurface({}, 4.mpx, Modifier.size(W.mpx, H.mpx).focusRequester(focus)) {
                            words = StageColors.Text
                        }
                    }
                }
            }
        }
        screen.leaveTouch()
        screen.runOnIdle { focus.requestFocus() }
    }

    @Test
    fun `on a light page it is dark and its words are light`() {
        show(StagePalette.Light)
        screen.drawn().isAt(W / 2, H / 2, StagePalette.Light.text, "the bar")
        assertEquals(StagePalette.Dark.text, words)
    }

    @Test
    fun `on a dark page and on a black one it is light as before`() {
        show(StagePalette.Oled)
        screen.drawn().isAt(W / 2, H / 2, SheetFocusFill, "the bar")
        assertEquals(StagePalette.Light.text, words)
    }

    @Test
    fun `the viewer's own frame stays over it`() {
        show(StagePalette.Light, FocusFrame(Color.Red, 4.dp))
        val seen = screen.drawn()
        seen.isAt(2, H / 2, Color.Red, "the frame")
        seen.isAt(W / 2, H / 2, StagePalette.Light.text, "the bar")
    }

    private companion object {
        const val W = 300
        const val H = 80
    }
}
