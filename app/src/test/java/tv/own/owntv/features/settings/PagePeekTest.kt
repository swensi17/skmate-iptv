package tv.own.owntv.features.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.more.SettingsPlace
import tv.own.owntv.features.more.lineOfGroup
import tv.own.owntv.features.shell.components.LocalSectionPage
import tv.own.owntv.features.shell.components.MarksPlace
import tv.own.owntv.features.shell.components.PEEK_REST_MS
import tv.own.owntv.features.shell.components.SettingsPeek
import tv.own.owntv.ui.theme.LocalInSettingsSheet
import tv.own.owntv.ui.theme.LocalStageAccentOverride
import tv.own.owntv.ui.theme.StageAccent

/** The section beside the settings list is its page itself, but the cursor never gets into it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
class PagePeekTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var line by mutableIntStateOf(lineOfGroup(FIRST))
    private val row = FocusRequester()
    private var opened = -1
    private var pageColours: Pair<StageAccent?, Boolean>? = null
    private var rowColours: Pair<StageAccent?, Boolean>? = null

    @Before
    fun show() {
        SettingsPlace.line = null
        screen.mainClock.autoAdvance = false
        screen.setContent {
            Row {
                Box(Modifier.width(300.dp).height(60.dp).testTag(LIST).focusable())
                CompositionLocalProvider(
                    LocalSectionPage provides { group ->
                        MarksPlace(lineOfGroup(group))
                        pageColours = LocalStageAccentOverride.current to LocalInSettingsSheet.current
                        StageSettingsPage("Page", "", "", {}, rememberScrollState()) {
                            rowColours = LocalStageAccentOverride.current to LocalInSettingsSheet.current
                            val asks = Modifier.focusRequester(row).testTag("$ROW$group")
                            Box(asks.fillMaxWidth().height(60.dp).focusable())
                        }
                    },
                    LocalStageAccentOverride provides StageAccent(Color.Red, Color.Red, Color.Red),
                    LocalInSettingsSheet provides true,
                ) { SettingsPeek(line) { opened = it } }
            }
        }
        settle()
        screen.onNodeWithTag(LIST).requestFocus()
        settle()
    }

    private fun settle() = screen.mainClock.advanceTimeBy(PEEK_REST_MS * 2)

    @Test
    fun `neither an arrow nor the page itself brings the cursor in`() {
        screen.onNodeWithTag(LIST).performKeyInput { pressKey(Key.DirectionRight) }
        settle()
        screen.onNodeWithTag(LIST).assertIsFocused()
        val isTaken = screen.runOnUiThread { runCatching { row.requestFocus() }.getOrDefault(false) }
        settle()
        assertFalse(isTaken)
        screen.onNodeWithTag("$ROW$FIRST").assertIsNotFocused()
        screen.onNodeWithTag(LIST).assertIsFocused()
    }

    @Test
    fun `its values are read in the colours of the app, its rows drawn in those of the sheet`() {
        assertEquals("as when it opens", null to false, pageColours)
        assertNotNull(rowColours?.first)
        assertTrue(rowColours?.second == true)
    }

    @Test
    fun `a click on the page opens it, looking at it does not`() {
        assertEquals(null, SettingsPlace.line)
        screen.onNodeWithTag("$ROW$FIRST").performClick()
        settle()
        assertEquals(lineOfGroup(FIRST), opened)
    }

    @Test
    fun `the page changes once the cursor stands still`() {
        line = lineOfGroup(SECOND)
        screen.mainClock.advanceTimeBy(PEEK_REST_MS / 2)
        screen.onNodeWithTag("$ROW$FIRST").assertExists()
        settle()
        screen.onNodeWithTag("$ROW$SECOND").assertExists()
        screen.onNodeWithTag("$ROW$FIRST").assertDoesNotExist()
    }

    private companion object {
        const val LIST = "list"
        const val ROW = "row"
        const val FIRST = 1
        const val SECOND = 2
    }
}
