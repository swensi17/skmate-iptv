@file:OptIn(InternalComposeTracingApi::class)

package tv.own.owntv.features.epg

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.ui.stage.Stage
import tv.own.owntv.ui.stage.drawn
import tv.own.owntv.ui.theme.mpx

/** Every step of a held key composed a new row and moved the focus into it: the longest work of the guide. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuideHeldKeyTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var made = 0
    private val grid = GuideGridState()
    private val focus = FocusRequester()
    private var isInside = false
    private val menus = mutableListOf<Pair<Long, EpgProgrammeEntity?>>()
    private val direction = mutableStateOf(LayoutDirection.Ltr)

    @Before
    fun open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        screen.setContent { Stage { Guide() } }
        screen.waitForIdle()
        screen.runOnIdle {
            focus.requestFocus()
            grid.setTime(30 * MINUTE)
        }
        screen.waitForIdle()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventEnd() = Unit
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                made++
            }
        })
    }

    @After
    fun close() = Composer.setTracer(null)

    @Suppress("FunctionNaming")
    @Composable
    private fun Guide() = CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
        val columns = GuideColumns(label = 400.mpx, hours = 1200.mpx, number = 40.mpx)
        val look = rememberGuideLook(columns)
        val places = rememberGuidePlaces(columns)
        val hours = remember { GuideHours(0L, 600 * MINUTE, 45 * MINUTE, pxPerMin = 6f) { 0 } }
        val clock = remember { GuideClock() }
        val painter = remember(look, places) {
            val label = GuideChannelPainter(look, places, { row, _ -> "$row" }, clock)
            GuideRowPainter(places, label, GuideTilePainter(look, hours, GuideMarks(), clock), clock)
        }
        val keys = remember { GuideKeys(grid) }
        SideEffect {
            keys.places = places
            keys.hours = hours
            keys.actions = GuideActions(
                isInside = { isInside }, onEnter = { isInside = true }, onRow = {}, onTime = grid::setTime,
                onOk = { _, _ -> }, onMenu = { ch, p -> menus += ch.id to p },
            )
            grid.show(rows)
        }
        GuideGrid(grid, painter, keys, focus, Modifier.size(1640.mpx, 600.mpx))
    }

    private fun press(code: Int, repeat: Int = 0) {
        screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, code, repeat)) }
        screen.waitForIdle()
    }

    private fun letGo(code: Int) {
        screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
        screen.waitForIdle()
    }

    @Test
    fun `held down nothing is composed and the focus stays`() {
        made = 0
        repeat(HELD) { press(KeyEvent.KEYCODE_DPAD_DOWN, it) }
        assertEquals(HELD, grid.focused)
        assertTrue(grid.hasFocus)
        assertTrue(grid.need.isHeld)
        assertEquals("composed", 0, made)
        letGo(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(false, grid.need.isHeld)
        assertTrue(grid.slots.any { it.row == HELD && it.cursor != NO_CURSOR })
    }

    @Test
    fun `inside a row the keys go through its programmes and a held one opens the menu`() {
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(isInside)
        made = 0
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("composed", 0, made)
        assertEquals("120", programmeAt(grid.programmes, grid.cursor)?.title)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_DPAD_CENTER, 1)
        letGo(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(0L to "60"), menus.map { (ch, p) -> ch to p?.title })
    }

    @Test
    fun `the rows are drawn in both directions`() {
        for (way in LayoutDirection.entries) {
            screen.runOnIdle { direction.value = way }
            screen.waitForIdle()
            val picture = screen.drawn()
            // The lit tile is the one with the cursor, and it is on the hours' side.
            val x = if (way == LayoutDirection.Ltr) 420 else 20
            val lit = picture.getPixel(x, 12)
            assertTrue("$way: ${Integer.toHexString(lit)}", lit != picture.getPixel(x, 112))
        }
    }

    private companion object {
        const val HELD = 40
        const val HOUR = 60
        val row = List(10) { programme(it * HOUR, (it + 1) * HOUR) }
        val rows = GuideRows(List(1_000) { channel(it.toLong()) }, 0L, 600 * MINUTE, programmes = { row })
    }
}
