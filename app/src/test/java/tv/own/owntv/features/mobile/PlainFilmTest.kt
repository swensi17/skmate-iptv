package tv.own.owntv.features.mobile

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.features.mobile.vod.VodPage
import tv.own.owntv.features.title.TitleUi

/** The page of a film in the light look: a poster of 120 by 180 and the words beside it, right under the bar. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlainFilmTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @After
    fun strongAgain() = lookOf(screen.activity, isLight = false)

    private fun name(isLight: Boolean): Rect {
        lookOf(screen.activity, isLight)
        screen.setContent {
            VodPage(
                TitleUi("Film", plot = "Words"), picture = true, actions = null, favourite = false, onFavourite = null,
                onBack = {},
            )
        }
        return screen.onNodeWithText("Film").fetchSemanticsNode().boundsInRoot
    }

    @Test
    fun `the name stands beside the poster at the top`() {
        val at = name(isLight = true)
        // The edge, the poster and the room after it; the foot of the poster under the bar.
        assertEquals(16f + 120f + 16f, at.left, 1f)
        assertTrue("$at", at.bottom <= 56f + 8f + 180f + 1f)
    }

    @Test
    fun `the full look keeps the room of the picture`() {
        val at = name(isLight = false)
        assertTrue("$at", at.bottom > 56f + 8f + 180f + 1f)
    }
}
