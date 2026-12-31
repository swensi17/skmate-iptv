package tv.own.owntv.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A long name under the cursor goes round twice and stands with its "…", as one that has no cursor. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarqueeEndTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private var laid: TextLayoutResult? = null
    private var name by mutableStateOf("A name too long to be seen whole")

    private val window = object : WindowInfo {
        override var isWindowFocused by mutableStateOf(true)
    }

    private fun open(passes: Int? = null) {
        screen.mainClock.autoAdvance = false
        val line = if (passes == null) Modifier.focusMarquee(true) else Modifier.focusMarquee(true, passes)
        screen.setContent {
            CompositionLocalProvider(LocalWindowInfo provides window) {
                BasicText(
                    name, Modifier.width(ROOM.dp).then(line),
                    onTextLayout = { laid = it },
                    maxLines = 1, overflow = marqueeOverflow(true),
                )
            }
        }
        screen.mainClock.advanceTimeByFrame()
        screen.waitForIdle()
    }

    private fun isCut(): Boolean = screen.runOnIdle { laid!!.isLineEllipsized(0) }

    @Test
    fun `it is whole on its way and cut with dots at the end`() {
        open()
        assertFalse(isCut())
        assertTrue("the line is longer than its room: ${laid!!.size}", laid!!.size.width > ROOM)
        val whole = marqueeMs(ROOM, laid!!.size.width, 30f, 2)
        screen.mainClock.advanceTimeBy(whole / 2)
        assertFalse("half the way", isCut())
        screen.mainClock.advanceTimeBy(whole)
        assertTrue("the end", isCut())
    }

    private fun goRound() {
        val whole = marqueeMs(ROOM, laid!!.size.width, 30f, 2)
        screen.mainClock.advanceTimeBy(whole * 3 / 2)
    }

    @Test
    fun `another name under the cursor goes round as the first did`() {
        open()
        goRound()
        assertTrue("the first has stopped", isCut())
        screen.mainClock.advanceTimeBy(60_000)
        assertTrue("and stands", isCut())
        screen.runOnIdle { name = "The programme that comes after it has a name still longer" }
        // Frame by frame: a line is laid out only as the screen comes to rest, and not while the clock alone runs on.
        repeat(FRAMES) {
            screen.mainClock.advanceTimeByFrame()
            screen.waitForIdle()
        }
        assertFalse("the second goes", isCut())
        goRound()
        assertTrue("and stops too", isCut())
    }

    @Test
    fun `under another window it stands and begins anew after it`() {
        open()
        screen.mainClock.advanceTimeBy(2_000)
        assertFalse(isCut())
        screen.runOnIdle { window.isWindowFocused = false }
        screen.mainClock.advanceTimeByFrame()
        assertTrue("it stands", isCut())
        screen.runOnIdle { window.isWindowFocused = true }
        // Nothing moved, so no frame was asked for until the page has heard of it.
        screen.waitForIdle()
        screen.mainClock.advanceTimeBy(100)
        assertFalse("it goes again", isCut())
    }

    @Test
    fun `the running line of the player has no end`() {
        open(Int.MAX_VALUE)
        screen.mainClock.advanceTimeBy(120_000)
        assertFalse(isCut())
    }

    private companion object {
        const val ROOM = 60
        const val FRAMES = 30
    }
}
