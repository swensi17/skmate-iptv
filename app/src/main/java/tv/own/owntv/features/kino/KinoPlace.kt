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

    /** Whether the cursor is on the cards now. */
    var isHeld = false
    val card = FocusRequester()
    val first = FocusRequester()
    val search = FocusRequester()

    /** Counts the times the cursor is sent to the cards. */
    var sent by mutableIntStateOf(0)
        private set
    private var from: String? = null

    /** The first row as it was drawn last, and the card the cursor was put on by itself. */
    private var head: String? = null
    private var landed: String? = null
    private val strips = HashMap<String, LazyListState>()

    fun strip(row: String): LazyListState = strips.getOrPut(row) { LazyListState() }

    /** Other films are shown: from their beginning. */
    fun turned() {
        grid = LazyGridState()
        at = null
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
        repeat(TRIES) { i ->
            withFrameNanos { }
            if (at != null && takes(card)) return
            if ((at == null || i >= PATIENCE) && takes(first)) {
                withFrameNanos { }
                landed = at
                return
            }
        }
        takes(search)
    }

    /**
     * The rows begin with [now]. One that comes in over the first row would stay out of sight, for the list holds on to
     * the row on top: it is shown, and the cursor goes to it when the viewer has not moved it yet.
     */
    suspend fun headed(now: String?) {
        val was = head
        head = now
        val isOnTop = list.firstVisibleItemIndex == 0 || list.layoutInfo.visibleItemsInfo.firstOrNull()?.key == was
        val isChanged = now != null && was != null && now != was
        if (!isChanged || !isOnTop) return
        val isUntouched = isHeld && at != null && at == landed
        list.scrollToItem(0)
        if (isUntouched) {
            at = null
            land()
        }
    }

    private fun takes(target: FocusRequester) = runCatching { target.requestFocus() }.getOrDefault(false)

    private companion object {
        const val TRIES = 14
        const val PATIENCE = 6
    }
}
