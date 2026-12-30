package tv.own.owntv.features.mobile

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.features.mobile.vod.MobilePoster
import tv.own.owntv.features.mobile.vod.PosterCard

/** The posters of a row are of one height, whatever is written under them: the row does not jump as it is scrolled. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PosterHeightTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private fun heights(isLow: Boolean): List<Int> {
        val cards = listOf(
            PosterCard("Up", null),
            PosterCard("Up", null, "2009"),
            PosterCard("A name that is long enough for more than two lines of a poster this narrow", null, "2009"),
        )
        val tall = IntArray(cards.size)
        screen.setContent {
            Row {
                cards.forEachIndexed { i, card ->
                    MobilePoster(card, {}, Modifier.width(90.dp).onSizeChanged { tall[i] = it.height }, isLow)
                }
            }
        }
        screen.waitForIdle()
        assertTrue(tall.all { it > 0 })
        return tall.toList()
    }

    @Test
    fun `a short name with no year takes the room of a long one`() {
        assertEquals(1, heights(isLow = false).distinct().size)
    }

    @Test
    fun `so it is in a low window`() {
        assertEquals(1, heights(isLow = true).distinct().size)
    }
}
