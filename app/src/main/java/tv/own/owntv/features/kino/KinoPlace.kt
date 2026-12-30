package tv.own.owntv.features.kino

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester

/** Where the viewer stands in the hall: how far it is scrolled, and the card the cursor comes back to. */
@Stable
internal class KinoPlace {
    val list = LazyListState()
    var grid by mutableStateOf(LazyGridState())
        private set

    /** The card the cursor was on last, "row|film". */
    var at by mutableStateOf<String?>(null)

    /** The card the cursor is on now. */
    var held: String? = null

    /** Whether the cursor is on the cards now. */
    var isHeld = false
    val card = FocusRequester()
    val first = FocusRequester()
    val search = FocusRequester()

    /** Counts the times the cursor is sent to the cards. */
    var sent by mutableIntStateOf(0)
        private set
    private var from: String? = null

    /** The first row as it was drawn last. */
    private var head: String? = null

    /** Whether the viewer has pressed a key on the cards: till then the cursor stands where it was put. */
    var isTouched = false

    /** The first card of each row as it was drawn last. */
    private val heads = HashMap<String, String>()
    private val strips = HashMap<String, LazyListState>()

    fun strip(row: String): LazyListState = strips.getOrPut(row) { LazyListState() }

    /** Other films are shown: from their beginning. */
    fun turned() {
        grid = LazyGridState()
        at = null
        isTouched = false
    }

    /** Into a studio or a collection by the card [key], and back to that card. */
    fun entered(key: String) {
        from = key
        sent++
    }

    fun left() {
        at = from
        from = null
        sent++
    }

    /** The card the cursor was on, else the first one; the search when there is none. */
    suspend fun land() {
        android.util.Log.w(KinoPlace::class.java.name, listOf<Any?>(3, at, held, isTouched, isHeld).joinToString())
        repeat(TRIES) { i ->
            withFrameNanos { }
            if (at != null && takes(card)) return
            if ((at == null || i >= PATIENCE) && takes(first)) return
        }
        takes(search)
    }

    /**
     * The rows begin with [now]. One that comes in over the first row would stay out of sight, for the list holds on to
     * the row on top: it is shown, and the cursor goes to its [card] when the viewer has not moved it yet.
     */
    suspend fun headed(now: String?, card: String? = null) {
        val was = head
        head = now
        val isOnTop = list.beginsWith(was)
        val isChanged = now != null && was != null && now != was
        android.util.Log.w(KinoPlace::class.java.name, listOf<Any?>(1, was, now, card, isChanged, isOnTop, list.firstVisibleItemIndex, isTouched, isHeld, at, held).joinToString())
        if (!isChanged || !isOnTop) return
        // The cursor may be in the menu by now: it comes back to the new first card then.
        val to = card?.takeIf { !isTouched }?.let { now + DIVIDER + it }
        if (to != null) at = to
        list.scrollToItem(0)
        if (to != null && isHeld) move(to)
    }

    /** The card the cursor leaves answers for the new one till it is drawn anew: asked until the cursor is there. */
    private suspend fun move(to: String) {
        repeat(TRIES) {
            withFrameNanos { }
            android.util.Log.w(KinoPlace::class.java.name, listOf<Any?>(2, to, held, at, list.firstVisibleItemIndex, isTouched).joinToString())
            if (held == to || isTouched) return
            at = to
            takes(card)
        }
    }

    /** The same along a row that begins with [now], unless the cursor is in it. */
    suspend fun begun(row: String, now: String?) {
        val was = heads[row]
        if (now != null) heads[row] = now
        val strip = strip(row)
        val isAtStart = strip.beginsWith(was)
        val isHere = isTouched && at?.startsWith(row + DIVIDER) == true
        val isMoved = was != null && was != now && isAtStart
        if (isMoved && !isHere) strip.scrollToItem(0)
    }

    /** Not scrolled: a new first item is out of sight or in the edge before the item [was]. */
    private fun LazyListState.beginsWith(was: String?): Boolean =
        firstVisibleItemIndex == 0 || layoutInfo.visibleItemsInfo.firstOrNull { it.offset >= 0 }?.key == was

    private fun takes(target: FocusRequester): Boolean {
        val was = runCatching { target.requestFocus() }
        android.util.Log.w("KNLOG", "take " + (if (target === card) "card" else if (target === first) "first" else "search") + " " + was + " at=" + at + " held=" + held + " top=" + list.firstVisibleItemIndex + "/" + list.firstVisibleItemScrollOffset + " rows=" + list.layoutInfo.visibleItemsInfo.map { it.key })
        return was.getOrDefault(false)
    }

    private companion object {
        const val DIVIDER = '|'
        const val TRIES = 14
        const val PATIENCE = 6
    }
}
