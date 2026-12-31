package tv.own.owntv.ui.stage

import android.app.Application
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.kino.KinoReader
import tv.own.owntv.core.kino.kinoRows
import tv.own.owntv.features.kino.HallMoveTest
import tv.own.owntv.features.kino.KinoEdges
import tv.own.owntv.features.kino.KinoKeys
import tv.own.owntv.features.kino.KinoPlace
import tv.own.owntv.features.kino.kinoRows
import tv.own.owntv.features.movies.PickPlace
import tv.own.owntv.features.sports.SportsBoardMemory
import tv.own.owntv.features.title.MorePlace
import java.lang.reflect.Modifier as Member

/** What a screen leaves behind for the way back to it: where its lists stood, and nothing of the screen itself. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class KeptScrollTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private var isOpen by mutableStateOf(true)

    private fun show(page: @Composable () -> Unit) {
        screen.setContent { if (isOpen) page() }
        screen.waitForIdle()
    }

    private fun open(now: Boolean) {
        screen.runOnIdle { isOpen = now }
        screen.waitForIdle()
    }

    private fun scroll(by: suspend () -> Unit) {
        screen.runOnIdle { runBlocking { by() } }
        screen.waitForIdle()
    }

    @Test
    fun `the hall stands where it was and holds nothing of its screen`() {
        val place = KinoPlace()
        val hall = KinoReader.hallOf(HallMoveTest.catalogue())
        val rows = kinoRows(hall.films, hall)
        val keys = KinoKeys(place, {}, { _, _ -> }, {}, { _, _ -> })
        show {
            LazyColumn(Modifier.fillMaxSize(), place.hall.shown()) {
                kinoRows(emptyList(), rows, keys, KinoEdges(20.dp, 20.dp))
            }
        }
        scroll { place.list.scrollToItem(ROW, GONE) }
        assertTrue("the look finds a screen that is there", wayToScreen(place) != null)
        open(false)
        assertNull(wayToScreen(place))
        assertEquals(ROW to GONE, place.list.firstVisibleItemIndex to place.list.firstVisibleItemScrollOffset)
        open(true)
        assertEquals(ROW to GONE, place.list.firstVisibleItemIndex to place.list.firstVisibleItemScrollOffset)
        assertTrue(place.list.layoutInfo.visibleItemsInfo.isNotEmpty())
    }

    @Test
    fun `a row that went out of sight comes back as it was`() {
        val rows = KeptRows()
        val page = keptList()
        show {
            LazyColumn(Modifier.fillMaxSize(), page.shown()) {
                items(ROWS) { n ->
                    LazyRow(state = rows.of("$n").shown()) { items(CARDS) { Box(Modifier.size(200.dp)) } }
                }
            }
        }
        scroll { rows.of("0").state.scrollToItem(ROW, GONE) }
        scroll { page.state.scrollToItem(ROWS - 1) }
        assertNull(wayToScreen(rows.of("0")))
        scroll { page.state.scrollToItem(0) }
        val row = rows.of("0").state
        assertEquals(ROW to GONE, row.firstVisibleItemIndex to row.firstVisibleItemScrollOffset)
        assertTrue(row.layoutInfo.visibleItemsInfo.isNotEmpty())
        open(false)
        assertNull(wayToScreen(rows))
    }

    @Test
    fun `the pages of titles, the picks and the sports hold nothing either`() {
        val more = MorePlace()
        val picks = PickPlace()
        val sports = SportsBoardMemory()
        val kino = KinoPlace()
        show {
            LazyColumn(Modifier.size(300.dp), more.page.shown()) {
                item { LazyRow(state = more.strip("a")) { items(CARDS) { Box(Modifier.size(90.dp)) } } }
                item { LazyRow(state = picks.strip("a")) { items(CARDS) { Box(Modifier.size(90.dp)) } } }
            }
            for (grid in listOf(sports.cards, kino.films)) {
                LazyVerticalGrid(GridCells.Fixed(2), Modifier.size(300.dp), grid.shown()) {
                    items(CARDS) { Box(Modifier.size(90.dp)) }
                }
            }
        }
        scroll { sports.grid.scrollToItem(ROW * 2, GONE) }
        open(false)
        for (kept in listOf(more, picks, sports, kino)) assertNull(wayToScreen(kept))
        assertEquals(ROW * 2 to GONE, sports.grid.firstVisibleItemIndex to sports.grid.firstVisibleItemScrollOffset)
    }

    /** The fields that lead from [root] to something drawn, or null. */
    private fun wayToScreen(root: Any): String? {
        val seen = java.util.IdentityHashMap<Any, Boolean>()
        val next = ArrayDeque(listOf(root to root.javaClass.simpleName))
        while (next.isNotEmpty()) {
            val (thing, way) = next.removeFirst()
            if (seen.put(thing, true) != null) continue
            if (thing is View || thing.javaClass.name in DRAWN) return way
            for ((name, value) in inside(thing)) {
                if (value != null) next += value to "$way > $name:${value.javaClass.simpleName}"
            }
        }
        return null
    }

    private fun inside(thing: Any): List<Pair<String, Any?>> = when {
        thing is Map<*, *> -> thing.entries.map { it.key.toString() to it.value }
        thing is Array<*> -> thing.map { "[]" to it }
        thing is Iterable<*> && thing.javaClass.name.startsWith("java.") -> thing.map { "[]" to it }
        OUTSIDE.any { thing.javaClass.name.startsWith(it) } -> emptyList()
        else -> generateSequence<Class<*>>(thing.javaClass) { it.superclass }
            .flatMap { it.declaredFields.asSequence() }
            .filter { !it.type.isPrimitive && !Member.isStatic(it.modifiers) }
            .filter { field -> runCatching { field.isAccessible = true }.isSuccess }
            .map { it.name to it.get(thing) }.toList()
    }

    private companion object {
        const val ROW = 3
        const val GONE = 40
        const val ROWS = 30
        const val CARDS = 40
        val DRAWN = setOf("androidx.compose.ui.node.LayoutNode", "androidx.compose.ui.node.InnerNodeCoordinator")
        val OUTSIDE = listOf("java.", "javax.", "jdk.", "sun.", "android.", "kotlin.reflect", "com.android.")
    }
}
