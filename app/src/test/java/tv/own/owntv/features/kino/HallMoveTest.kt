package tv.own.owntv.features.kino

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.kino.KinoHall
import tv.own.owntv.core.kino.KinoReader
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.kinoRows

/** How much of the hall is made anew when the cursor moves, on a catalogue as large as the real one. */
@OptIn(InternalComposeTracingApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HallMoveTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    /** How many times each part was made since the last [watched]. */
    private val made = HashMap<String, Int>()
    private val hall: KinoHall = KinoReader.hallOf(catalogue())
    private val rows: List<KinoRow> = kinoRows(hall.films, hall)
    private val place = KinoPlace()

    @Before
    fun open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        screen.mainClock.autoAdvance = false
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventEnd() = Unit
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                made.merge(info.substringBefore(" (").substringAfterLast('.'), 1, Int::plus)
            }
        })
        val keys = KinoKeys(place, {}, { _, _ -> }, {}, { _, _ -> })
        val edges = KinoEdges(20.dp, 20.dp)
        screen.setContent {
            LazyColumn(Modifier.fillMaxSize(), place.list) { kinoRows(emptyList(), rows, keys, edges) }
        }
        rest()
        screen.runOnIdle { place.first.requestFocus() }
        rest()
    }

    @After
    fun close() = Composer.setTracer(null)

    private fun rest() {
        screen.mainClock.advanceTimeBy(1_000)
        screen.waitForIdle()
    }

    /** What is made anew by a press of [code]. */
    private fun watched(code: Int): Map<String, Int> {
        made.clear()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(action, code)) }
        }
        rest()
        println("made by $code: ${made.entries.sortedByDescending { it.value }.take(25)}")
        return HashMap(made)
    }

    @Test
    fun `a step along a row makes anew the two cards the cursor went between`() {
        val was = place.at
        watched(KeyEvent.KEYCODE_DPAD_RIGHT)
        val step = watched(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("the cursor has moved", place.at != was)
        assertTrue("cards: ${step["KinoCard"]}", (step["KinoCard"] ?: 0) <= MOST_CARDS)
        assertEquals("the rows stay", null, step["kinoStrip"])
    }

    @Test
    fun `a step down does not make anew the rows that are there`() {
        val step = watched(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("rows: ${step["kinoStrip"]}", (step["kinoStrip"] ?: 0) <= 2)
    }

    @Test
    fun `the catalogue is read and its rows are made`() {
        val text = catalogue()
        fun spent(what: () -> Unit): Long = List(TIMES) {
            val from = System.nanoTime()
            what()
            (System.nanoTime() - from) / 1_000
        }.sorted()[TIMES / 2]
        println("read, mcs: ${spent { KinoReader.hallOf(text) }}; rows, mcs: ${spent { kinoRows(hall.films, hall) }}")
        val last = LastMade<List<KinoRow>>()
        val first = last.of(hall) { kinoRows(hall.films, hall) }
        val again = spent { assertSame(first, last.of(hall) { kinoRows(hall.films, hall) }) }
        println("rows of a hall opened again, mcs: $again")
        assertTrue(rows.size > 15)
    }

    internal companion object {
        private const val MOST_CARDS = 4
        private const val TIMES = 15
        private const val FILMS = 944
        private const val STUDIOS = 64
        private const val SETS = 210

        fun catalogue(): String {
            val genres = "комедия драма боевик фантастика мелодрама детектив семейный военный мультфильм".split(' ')
            val films = List(FILMS) { n ->
                JSONObject(
                    mapOf(
                        "id" to "m$n", "n" to "Фильм $n",
                        "p" to "/poster$n.jpg", "b" to "/still$n.jpg", "y" to 1990 + n % 36,
                        "s" to "studios", "r" to 5 + n % 5, "v" to 100 + n * 7, "h" to n % 300, "yt" to listOf("key$n"),
                        "g" to listOf(genres[n % genres.size], genres[n / 9 % genres.size]),
                        "o" to listOf("s${n % STUDIOS}"), "x" to listOf("k${n % SETS}", "k${n / 5 % SETS}"),
                        "d" to "О фильме $n ".repeat(12),
                    ),
                )
            }
            val looks = listOf("theme", "set", "universe", "land", "show", "person", "now")
            return JSONObject(
                mapOf(
                    "films" to films,
                    "studios" to List(STUDIOS) {
                        JSONArray(listOf("s$it", "Студия $it", "", if (it % 3 == 0) "ru" else ""))
                    },
                    "sets" to List(SETS) { JSONArray(listOf("k$it", "Подборка $it", looks[it % looks.size])) },
                    "top" to List(20) { "m${it * 11}" },
                ),
            ).toString()
        }
    }
}
