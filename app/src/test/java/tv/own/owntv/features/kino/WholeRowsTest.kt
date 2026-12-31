package tv.own.owntv.features.kino

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.picks.PickKind
import tv.own.owntv.core.picks.PickRow
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.movies.PickCard
import tv.own.owntv.features.movies.PickFrame
import tv.own.owntv.features.movies.PickKeys
import tv.own.owntv.features.movies.PickPlace
import tv.own.owntv.features.movies.PickShelf
import tv.own.owntv.features.movies.key
import tv.own.owntv.features.movies.pickRows
import tv.own.owntv.ui.stage.ListGrid

/** How the posters move under the remote: a grid by whole rows, a row of picks without a jump. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class WholeRowsTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private fun open(content: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        screen.mainClock.autoAdvance = false
        screen.setContent(content)
        rest()
    }

    private fun rest() {
        screen.mainClock.advanceTimeBy(1_000)
        screen.waitForIdle()
    }

    private fun press(code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(action, code)) }
        }
    }

    @Test
    fun `no row of the media library is left cut by the top edge`() {
        val place = KinoPlace()
        // Some have no year: their cards are a line lower.
        val films = List(FILMS) { film(it, if (it % 4 == 0) 0 else 2000 + it % 20) }
        val view = KinoView(KinoShow.Loading, KinoPick(), films)
        open { KinoGrid(place, view, films, KinoEdges(20.dp, 20.dp), {}) {} }
        screen.runOnIdle { place.first.requestFocus() }
        rest()
        for (step in 1..STEPS) {
            val was = place.at
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            rest()
            assertTrue("the cursor has moved", place.at != was)
            val info = place.grid.layoutInfo
            val cut = info.visibleItemsInfo.filter {
                val top = it.offset.y - info.viewportStartOffset
                top < -1 && top + it.size.height > 1
            }
            assertEquals("cut after $step", emptyList<Int>(), cut.map { it.index })
        }
        assertTrue("the grid has moved", place.grid.firstVisibleItemIndex > 0)
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Test
    fun `a row of picks goes along without a jump`() {
        val row = PickRow(PickKind.NOW, null, List(PICKS) { it.toLong() })
        val place = PickPlace().apply { hold(listOf(row)) { it } }
        val shelf = PickShelf(listOf(row), place) { PickCard(it, "Film $it", null, 2020, null) }
        val frame = PickFrame(98.dp, 147.dp, 42.dp, 32.dp)
        open {
            CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
                ListGrid(
                    GridCells.Fixed(7), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = frame.start, end = frame.end),
                ) { pickRows(shelf, frame, "All", PickKeys({})) }
            }
        }
        screen.runOnIdle { place.card.requestFocus() }
        rest()
        val state = place.strips.of(row.key).state
        fun at() = screen.runOnIdle {
            val first = state.layoutInfo.visibleItemsInfo.first()
            first.index * (first.size + state.layoutInfo.mainAxisItemSpacing) - first.offset
        }
        var most = 0
        repeat(PICKS - 1) {
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            var was = at()
            repeat(FRAMES) {
                screen.mainClock.advanceTimeByFrame()
                val now = at()
                most = maxOf(most, abs(now - was))
                was = now
            }
            rest()
        }
        println("the longest step of a frame: $most px")
        assertTrue("the row has moved", at() > 0)
        assertTrue("$most px in a frame", most < CARD / 2)
    }

    private fun film(n: Int, year: Int) = KinoItem(
        key = "m$n", isSeries = false, name = "Film $n", year = year, genres = emptyList(), countries = emptyList(),
        minutes = null, mark = null, votes = 0, heat = 0, poster = null, stillPath = null, plot = "", from = "studios",
        studios = emptyList(), sets = emptyList(), links = emptyList(),
    )

    private companion object {
        const val FILMS = 80
        const val STEPS = 5
        const val PICKS = 14
        const val FRAMES = 40

        /** The width of a poster in pixels. */
        const val CARD = 196
    }
}
