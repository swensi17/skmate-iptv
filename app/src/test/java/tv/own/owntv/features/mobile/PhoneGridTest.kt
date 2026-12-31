package tv.own.owntv.features.mobile

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoRowId
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.core.kino.KinoTiles
import tv.own.owntv.features.mobile.kino.PhoneShelf
import tv.own.owntv.features.mobile.kino.ShelfActions
import tv.own.owntv.features.mobile.kino.ShelfGrid

/** The light look of the hall: one row at a time, picked by its name, and each keeps its place. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneGridTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var rows by mutableStateOf<List<KinoRow>>(emptyList())
    private var shelf by mutableStateOf(PhoneShelf())
    private var opened: String? = null
    private var pick: KinoPick? = null

    private fun film(name: String) = KinoItem(
        key = name, isSeries = false, name = name, year = 2020, genres = emptyList(), countries = emptyList(),
        minutes = null, mark = null, votes = 0, heat = 0, poster = null, stillPath = null, plot = "", from = "",
        studios = emptyList(), sets = emptyList(), links = emptyList(),
    )

    private fun films(id: KinoRowId, name: String, count: Int) =
        KinoFilms(id, KinoLook.POSTER, List(count) { film("$name ${it + 1}") }, title = name)

    private fun show(vararg shown: KinoRow) {
        rows = shown.toList()
        screen.setContent { ShelfGrid(rows, emptyList(), shelf, ShelfActions({ opened = it.name }, {}, { pick = it })) }
        screen.waitForIdle()
    }

    private fun isThere(text: String) = screen.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private val war = films(KinoRowId.WAR, "War", 60)
    private val love = films(KinoRowId.LOVE, "Love", 3)

    @Test
    fun `it begins with the first row and a name brings another`() {
        show(war, love)
        screen.onNodeWithText("War 1").assertIsDisplayed()
        assertTrue(!isThere("Love 1"))
        screen.onNodeWithText("Love").performClick()
        screen.onNodeWithText("Love 1").assertIsDisplayed()
        assertTrue(!isThere("War 1"))
        screen.onNodeWithText("Love 2").performClick()
        assertEquals("Love 2", opened)
    }

    @Test
    fun `each row keeps its place, after a turn as well`() {
        show(war, love)
        screen.runOnIdle { runBlocking { shelf.grid(war.key).scrollToItem(30) } }
        screen.waitForIdle()
        val stood = shelf.grid(war.key).firstVisibleItemIndex
        assertTrue("$stood", stood > 0)
        screen.onNodeWithText("Love").performClick()
        screen.onNodeWithText("War").performClick()
        screen.waitForIdle()
        assertEquals(stood, shelf.grid(war.key).firstVisibleItemIndex)
        val saved = with(PhoneShelf.Saver) { SaverScope { true }.save(shelf) }
        val again = PhoneShelf.Saver.restore(checkNotNull(saved))
        assertEquals(war.key, again?.picked)
        assertEquals(stood, again?.grid(war.key)?.firstVisibleItemIndex)
    }

    /** The films of a row, counting how often a card asks for its own. */
    private class Asked(private val films: List<KinoItem>) : AbstractList<KinoItem>() {
        var times = 0
        override val size get() = films.size
        override fun get(index: Int): KinoItem = films[index].also { times++ }
    }

    /** A finger lies on the cards of the row and is taken off again. */
    private fun touch(key: String) {
        val finger = CompletableDeferred<Unit>()
        screen.runOnIdle { CoroutineScope(Dispatchers.Main).launch { shelf.grid(key).scroll { finger.await() } } }
        screen.waitForIdle()
        assertTrue(shelf.grid(key).isScrollInProgress)
        finger.complete(Unit)
        screen.waitForIdle()
        assertTrue(!shelf.grid(key).isScrollInProgress)
    }

    @Test
    fun `a finger that starts and stops builds no card anew`() {
        val asked = Asked(war.items)
        show(KinoFilms(KinoRowId.WAR, KinoLook.POSTER, asked, title = "War"), love)
        asked.times = 0
        touch(war.key)
        assertEquals(0, asked.times)
    }

    @Test
    fun `the row read stays when another comes in before it`() {
        show(war)
        touch(war.key)
        screen.runOnIdle { rows = listOf(love, war) }
        screen.waitForIdle()
        assertEquals(war.key, shelf.picked)
        assertTrue(!isThere("Love 1"))
    }

    @Test
    fun `a row that is gone gives way to the first, and with none there is nothing`() {
        show(war, love)
        screen.onNodeWithText("Love").performClick()
        screen.runOnIdle { rows = listOf(war) }
        screen.onNodeWithText("War 1").assertIsDisplayed()
        screen.runOnIdle { rows = emptyList() }
        screen.waitForIdle()
        assertTrue(!isThere("War 1") && !isThere("War"))
        assertNull(PhoneShelf().of(emptyList()))
    }

    @Test
    fun `studios stand two in a line and open their films`() {
        val tiles = List(4) { KinoTile("s$it", "Studio $it", isStudio = true, pic = null) }
        show(KinoTiles(KinoRowId.STUDIOS, KinoLook.STUDIO, tiles, "Studios"))
        val tops = tiles.map { screen.onNodeWithText(it.name).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops[0], tops[1], 1f)
        assertTrue("$tops", tops[2] > tops[1] + 1f)
        screen.onNodeWithText("Studio 3").performClick()
        assertEquals("s3", pick?.studio)
    }
}
