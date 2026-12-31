package tv.own.owntv.ui.stage

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.theme.LocalFocusFrame
import tv.own.owntv.ui.theme.focusFrame

/** The saved frame comes after the first picture, and the focus moves under it: nothing around it may be lost. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class FocusRingChangeTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var width by mutableIntStateOf(2)
    private var colour by mutableStateOf("")
    private var lit by mutableStateOf(true)

    @Test
    fun `a saved width comes after the first picture`() {
        show { Element(lit) }
        for (saved in listOf(1, 4, 6, 2, 1)) {
            width = saved
            screen.waitForIdle()
            assertEquals("kept", heard)
        }
        width = 2
        colour = "#F5B400"
        screen.waitForIdle()
        assertEquals("kept", heard)
    }

    @Test
    fun `the focus comes and goes under a thin frame`() {
        width = 1
        show { Element(lit) }
        repeat(4) {
            lit = !lit
            screen.waitForIdle()
            assertEquals("kept", heard)
        }
    }

    @Test
    fun `the rows of a list take the focus in turn`() {
        show {
            for (i in 0..2) {
                val place = Modifier.size(80.dp).testTag("row$i")
                StageSurface({}, radius = 4.dp, modifier = place, focusStyle = Styles[i]) {
                    val name = remember { "row $i" }
                    BasicText(name)
                }
            }
        }
        for (saved in listOf(1, 2, 6)) {
            width = saved
            for (i in listOf(0, 1, 2, 1)) {
                screen.onNodeWithTag("row$i").requestFocus()
                screen.waitForIdle()
                screen.onNodeWithTag("row$i").assertIsDisplayed()
            }
        }
    }

    private var heard = ""

    @Composable
    private fun Element(focused: Boolean) {
        val before = remember { StringBuilder("ke") }
        val ring = Modifier.chosenFocusRing(focused)
        val after = remember { StringBuilder("pt") }
        val last = remember { mutableStateOf(1) }
        BasicText("${last.value}", ring.size(40.dp))
        heard = "$before$after"
    }

    private fun show(content: @Composable () -> Unit) {
        screen.setContent {
            CompositionLocalProvider(LocalFocusFrame provides focusFrame(colour, width)) { Column { content() } }
        }
        screen.waitForIdle()
    }

    private companion object {
        val Styles = listOf(StageFocus.FX, StageFocus.FILLED, StageFocus.POSTER)
    }
}
