package tv.own.owntv.features.title

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R
import tv.own.owntv.ui.stage.LightFocusFill
import tv.own.owntv.ui.stage.Stage
import tv.own.owntv.ui.stage.drawn
import tv.own.owntv.ui.stage.isAt
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx

/** A film's page comes over its first frames: Watch is there and lit in the first, and nothing moves after it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TitleStepsTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private var isWhole by mutableStateOf(false)

    private fun text(id: Int) = screen.activity.getString(id)

    private fun spot(id: Int): Rect =
        screen.onNodeWithText(text(id), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun showButtons() = screen.setContent {
        Stage {
            CompositionLocalProvider(LocalStagePalette provides StagePalette.Light) {
                Box(Modifier.fillMaxSize().background(StagePalette.Light.page)) {
                    TitleButtons(
                        TitleActions(
                            resumeMs = null, onPlay = {}, favourite = false, onFavourite = {},
                            watched = false, onTrailer = {},
                        ),
                        FocusRequester(), FocusRequester(), Modifier.width(ROOM.mpx),
                        isLitAhead = !isWhole, isWhole = isWhole,
                    )
                }
            }
        }
    }

    @Test
    fun `Watch is lit before the window has the keys, and stays where it is`() {
        showButtons()
        val play = spot(R.string.home_trending_play)
        screen.onNodeWithText(text(R.string.home_trending_trailer)).assertDoesNotExist()
        screen.drawn().isAt(EDGE, play.center.y.toInt(), LightFocusFill, "the bar of Watch")

        screen.runOnIdle { isWhole = true }
        screen.waitForIdle()
        assertEquals(play, spot(R.string.home_trending_play))
        screen.onNodeWithText(text(R.string.home_trending_trailer)).assertExists()
        assertEquals(1, screen.onAllNodesWithText(text(R.string.home_trending_trailer)).fetchSemanticsNodes().size)
        screen.onNodeWithContentDescription(favouriteName()).assertExists()
    }

    private fun favouriteName(): String = text(R.string.content_add_favourite)

    @Test
    fun `the rest of the page comes frame by frame`() {
        screen.mainClock.autoAdvance = false
        lateinit var steps: TitleSteps
        screen.setContent { steps = rememberTitleSteps { false } }
        val seen = mutableListOf(steps.hasFirstScreen to steps.isWhole)
        repeat(FRAMES) {
            screen.mainClock.advanceTimeByFrame()
            screen.waitForIdle()
            seen += steps.hasFirstScreen to steps.isWhole
        }
        assertEquals(false to false, seen.first())
        assertTrue("first screen before the rest: $seen", seen.contains(true to false))
        assertEquals(true to true, seen.last())
    }

    @Test
    fun `a page come back to is whole at once`() {
        screen.mainClock.autoAdvance = false
        val steps = TitleSteps(isWhole = true)
        assertTrue(steps.hasFirstScreen && steps.hasParts && steps.isWhole)
        assertFalse(TitleSteps(isWhole = false).hasParts)
    }

    private companion object {
        const val ROOM = 1160
        const val EDGE = 10
        const val FRAMES = 6
    }
}
