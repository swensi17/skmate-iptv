package tv.own.owntv.features.kino

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import tv.own.owntv.ui.stage.KeptRows
import tv.own.owntv.ui.stage.keptGrid
import tv.own.owntv.ui.stage.keptList

/** Where the viewer stands in the hall: how far it is scrolled, and the card the cursor comes back to. */
@Stable
internal class KinoPlace {
    val hall = keptList()
    val list: LazyListState get() = hall.state
    var films by mutableStateOf(keptGrid())
        private set
    val grid: LazyGridState get() = films.state

    /** How much room there was under the last row: with less of it the list would not come back as far as it was. */
    var foot: Float? = null

    /** The card the cursor was on last, "row|film". */
    var at by mutableStateOf<String?>(null)

    /** The card the cursor is on now. */
    var held: String? = null

    /** Whether the cursor is on the cards now. */
    var isHeld = false
        set(value) {
            field = value
            if (value) isPut = true
        }

    /** The cursor was put on the cards. Gone with no key pressed, it went with its card, not to the menu. */
    var isPut = false
    val card = FocusRequester()
    val first = FocusRequester()
    val search = FocusRequester()

    /** Counts the times the cursor is sent to the cards. */
    var sent by mutableIntStateOf(0)
        private set
    private var from: String? = null

    /** The first row as it was drawn last. */
    private var head: String? = null
    private var headCard: String? = null

    /** Whether the viewer has pressed a key on the cards: till then the cursor stands where it was put. */
    var isTouched = false

    /** The first card of each row as it was drawn last. */
    private val heads = HashMap<String, String>()
    private val strips = KeptRows()

    /** What the grid shows: the filters and the words looked for. */
    private var shown: Any? = null

    @Composable
    fun strip(row: String): LazyListState = strips.of(row).shown()

    /** Other films are shown: from their beginning. */
    fun turned() {
        films = keptGrid()
        at = null
        isTouched = false
        isPut = false
    }

    /** Another [asked] begins the grid anew: by itself it would go after the card that stood first in the old one. */
    suspend fun shows(asked: Any) {
        if (shown == asked) return
        shown = asked
        grid.scrollToItem(0)
    }

    /** Into a studio or a collection by the card [key], and back to that card. */
    fun entered(key: String) {
        from = key
        sent++
    }

    fun left() {
        at = from
        from = null
        // The viewer has been here: the cursor stays on that card whatever the first row is by now.
        isTouched = true
        sent++
    }

    /** The card the cursor was on, else the first one; the search when there is none. */
    suspend fun land() {
        repeat(TRIES) { i ->
            withFrameNanos { }
            if (at != null && takes(card)) return
            if ((at == null || i >= PATIENCE) && takes(first)) return
        }
        takes(search)
    }

    /**
     * The rows begin with [now] and its [card]. One that comes in over the first row would stay out of sight, for the
     * list holds on to the row on top: it is shown. The first card may change under the cursor as well, a film of a
     * playlist coming in for the same one of the hall: till the viewer has moved the cursor, it goes to the new one.
     */
    suspend fun headed(now: String?, card: String? = null) {
        val was = head
        val old = headCard
        head = now
        headCard = card
        val isSame = now == was && card == old
        if (now == null || was == null || isSame) return
        // The row the cursor fell into may have come to the top already.
        val to = card?.takeIf { !isTouched && list.firstVisibleItemIndex <= 1 }?.let { now + DIVIDER + it }
        if (to == null) {
            if (now != was && list.beginsWith(was)) list.scrollToItem(0)
            return
        }
        at = to
        list.scrollToItem(0)
        move(to)
    }

    /**
     * The card the cursor leaves answers for the new one till it is drawn anew, and a card that is gone gives the
     * cursor to another row: asked until the cursor is there. In the menu it stays, and comes back to the new card.
     */
    private suspend fun move(to: String) {
        repeat(TRIES) {
            withFrameNanos { }
            if (held == to || isTouched) return
            at = to
            if (isHeld || isPut) takes(card)
        }
    }

    /** The same along a row that begins with [now], unless the cursor is in it. */
    suspend fun begun(row: String, now: String?) {
        val was = heads[row]
        if (now != null) heads[row] = now
        val strip = strips.of(row).state
        val isAtStart = strip.beginsWith(was)
        val isHere = isTouched && at?.startsWith(row + DIVIDER) == true
        val isMoved = was != null && was != now && isAtStart
        if (isMoved && !isHere) strip.scrollToItem(0)
    }

    private fun takes(target: FocusRequester) = runCatching { target.requestFocus() }.getOrDefault(false)

    private companion object {
        const val DIVIDER = '|'
        const val TRIES = 14
        const val PATIENCE = 6
    }
}

/** Not scrolled: a new first item is out of sight or in the edge before the item [was]. */
private fun LazyListState.beginsWith(was: String?): Boolean =
    firstVisibleItemIndex == 0 || layoutInfo.visibleItemsInfo.firstOrNull { it.offset >= 0 }?.key == was
