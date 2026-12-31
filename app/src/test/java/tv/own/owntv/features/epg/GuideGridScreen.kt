@file:OptIn(InternalComposeTracingApi::class)

package tv.own.owntv.features.epg

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Rule
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.ui.stage.Stage
import tv.own.owntv.ui.theme.mpx

/** The grid of the guide alone on the screen, a thousand channels with the same day of programmes. */
abstract class GuideGridScreen {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    protected var made = 0
    internal val grid = GuideGridState()
    private val focus = FocusRequester()
    protected var isInside = false
    internal val menus = mutableListOf<Pair<Long, EpgProgrammeEntity?>>()
    internal val watched = mutableListOf<Pair<Long, EpgProgrammeEntity?>>()
    internal val font = mutableFloatStateOf(1f)
    internal val direction = mutableStateOf(LayoutDirection.Ltr)

    @Before
    fun open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        screen.setContent { Stage { Larger { Guide() } } }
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

    /** The letters as large as the viewer made them. */
    @Suppress("FunctionNaming")
    @Composable
    private fun Larger(content: @Composable () -> Unit) {
        val usual = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(usual.density, font.floatValue), content = content)
    }

    @After
    fun close() = Composer.setTracer(null)

    /** What stands over the grid, if the test needs it. */
    @Suppress("FunctionNaming")
    @Composable
    protected open fun Above() = Unit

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
                onOk = { ch, p -> watched += ch.id to p }, onMenu = { ch, p -> menus += ch.id to p },
            )
            grid.show(rows)
        }
        Above()
        GuideSpeech(grid)
        GuideGrid(grid, painter, keys, focus, Modifier.size(1640.mpx, 600.mpx))
    }

    protected fun press(code: Int, repeat: Int = 0) {
        screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, code, repeat)) }
        screen.waitForIdle()
    }

    protected fun letGo(code: Int) {
        screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
        screen.waitForIdle()
    }

    internal companion object {
        const val HOUR = 60
        const val EMPTY = 2L
        const val LONG = 3L

        /** On all day: longer than the screen. */
        val long = listOf(programme(0, 600, "Долгая передача с названием шире экрана ".repeat(5)))
        val row = List(10) { programme(it * HOUR, (it + 1) * HOUR) }
        val rows = GuideRows(
            List(1_000) { channel(it.toLong()) }, 0L, 600 * MINUTE,
            programmes = { ch ->
                when (ch.id) {
                    EMPTY -> emptyList()
                    LONG -> long
                    else -> row
                }
            },
        )
    }
}
