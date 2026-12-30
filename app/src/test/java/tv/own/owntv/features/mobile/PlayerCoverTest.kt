package tv.own.owntv.features.mobile

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import tv.own.owntv.features.mobile.player.PlayerCover
import tv.own.owntv.features.mobile.player.PlayerQuiet
import tv.own.owntv.features.mobile.player.PlayerShade

/** The buttons over a film darken only what is under them, and in the light look they are there at once. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerCoverTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var isShown by mutableStateOf(true)

    @After
    fun strongAgain() = lookOf(screen.activity, isLight = false)

    private fun show(hasFailed: Boolean) {
        screen.setContent {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                PlayerCover(
                    isShown, WindowInsets(0, 0, 0, 0),
                    top = { Box(it.fillMaxWidth().height(56.dp).testTag("top")) },
                    middle = { Box(it.size(48.dp).testTag("middle")) },
                    bottom = { Box(it.fillMaxWidth().height(48.dp)) },
                    hasFailed = hasFailed,
                )
            }
        }
        screen.waitForIdle()
    }

    /** How light the screen is at its top, over its middle and at its foot, 0 to 255. */
    private fun greys(): List<Int> {
        val root = screen.activity.findViewById<View>(android.R.id.content)
        val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        screen.runOnUiThread { root.draw(Canvas(picture)) }
        return listOf(4, root.height / 3, root.height - 4).map { picture.getPixel(root.width / 2, it) and 0xFF }
    }

    @Test
    fun `only the strips are dark over a film`() {
        lookOf(screen.activity, isLight = true)
        show(hasFailed = false)
        assertEquals(listOf(102, 255, 102), greys())
    }

    @Test
    fun `all of it is dark under words of a failure`() {
        lookOf(screen.activity, isLight = true)
        show(hasFailed = true)
        assertEquals(listOf(102, 102, 102), greys())
        assertTrue(screen.onAllNodesWithTag("middle").fetchSemanticsNodes().isEmpty())
    }

    /** How many frames after the tap the buttons are still there. */
    private fun framesToGo(): Int {
        screen.mainClock.autoAdvance = false
        screen.runOnUiThread { isShown = false }
        var frames = 0
        while (frames < MOST && screen.onAllNodesWithTag("top").fetchSemanticsNodes().isNotEmpty()) {
            screen.mainClock.advanceTimeByFrame()
            frames++
        }
        return frames
    }

    @Test
    fun `in the light look they go at once`() {
        lookOf(screen.activity, isLight = true)
        show(hasFailed = false)
        val frames = framesToGo()
        assertTrue("$frames frames", frames <= FEW)
    }

    @Test
    fun `in the full look they fade`() {
        lookOf(screen.activity, isLight = false)
        show(hasFailed = false)
        val frames = framesToGo()
        assertTrue("$frames frames", frames > FEW)
    }

    @Test
    fun `words are clear on a strip over a white picture`() {
        val ground = PlayerShade.compositeOver(Color.White)
        listOf(Color.White, PlayerQuiet.compositeOver(ground)).forEach {
            val contrast = (it.luminance() + 0.05f) / (ground.luminance() + 0.05f)
            assertTrue("$contrast", contrast >= 4.5f)
        }
    }

    private companion object {
        const val MOST = 60
        const val FEW = 4
    }
}
