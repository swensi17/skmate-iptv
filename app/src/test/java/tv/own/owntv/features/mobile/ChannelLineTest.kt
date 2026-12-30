package tv.own.owntv.features.mobile

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.mobile.live.MobileProgress
import tv.own.owntv.features.mobile.live.NowLine

/** What stands under the name of a channel: the programme, and a plain bar where the look has room for it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChannelLineTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @After
    fun strongAgain() = lookOf(screen.activity, isLight = false)

    /** The heights of the line of a channel that is not watched and of one that is. */
    private fun heights(isLight: Boolean): Pair<Int, Int> {
        lookOf(screen.activity, isLight)
        val now = XtEpgEntry("News", null, 0L, 100L)
        val tall = IntArray(2)
        screen.setContent {
            Column {
                listOf(false, true).forEachIndexed { i, playing ->
                    Column(Modifier.onSizeChanged { tall[i] = it.height }) { NowLine(now, 50L, playing) }
                }
            }
        }
        screen.waitForIdle()
        return tall[0] to tall[1]
    }

    @Test
    fun `in the light look only the watched one has a bar`() {
        val (quiet, playing) = heights(isLight = true)
        assertTrue("$quiet $playing", quiet in 1 until playing)
    }

    @Test
    fun `in the full look both have it`() {
        val (quiet, playing) = heights(isLight = false)
        assertEquals(playing, quiet)
    }

    /** The red of the bar's very corners, start and end of the glass. */
    private fun ends(direction: LayoutDirection): Pair<Boolean, Boolean> {
        screen.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(Modifier.fillMaxSize().background(Color.Black)) { MobileProgress(0.5f, color = Color.Red) }
            }
        }
        screen.waitForIdle()
        val root = screen.activity.findViewById<View>(android.R.id.content)
        val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        screen.runOnUiThread { root.draw(Canvas(picture)) }
        val red = android.graphics.Color.RED
        return (picture.getPixel(0, 0) == red) to (picture.getPixel(root.width - 1, 0) == red)
    }

    @Test
    fun `the bar is square and fills from the left`() = assertEquals(true to false, ends(LayoutDirection.Ltr))

    @Test
    fun `in Arabic it fills from the right`() = assertEquals(false to true, ends(LayoutDirection.Rtl))
}
