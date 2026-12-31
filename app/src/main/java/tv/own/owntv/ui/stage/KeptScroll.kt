package tv.own.owntv.ui.stage

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * How far a list is scrolled, for what outlives its screen: the item on top and how far that one has gone. A list's own
 * state leads to everything that was drawn in the list, so it is here only while the list is on screen.
 */
@Stable
internal class KeptScroll<S : Any>(private val make: (Int, Int) -> S, private val spotOf: (S) -> Pair<Int, Int>) {
    private var spot = 0 to 0

    /** Not a state of Compose: its earlier values would go on holding the screen. */
    private var held: S? = null
    private var shownBy = 0

    /** Counts the states let go, so whoever reads [state] asks for the next one. */
    private var letGo by mutableIntStateOf(0)

    /** The state of the list on screen; before there is one, of a list that begins where the last one stood. */
    val state: S
        get() = letGo.let { held ?: make(spot.first, spot.second).also { now -> held = now } }

    /** [state] for the list itself. With the last list that shows it gone, only the place is kept. */
    @Composable
    fun shown(): S {
        DisposableEffect(this) {
            shownBy++
            onDispose {
                shownBy--
                if (shownBy == 0) {
                    held?.let { spot = spotOf(it) }
                    held = null
                    letGo++
                }
            }
        }
        return state
    }
}

internal fun keptList() =
    KeptScroll({ item, gone -> LazyListState(item, gone) }) {
        it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset
    }

internal fun keptGrid() =
    KeptScroll({ item, gone -> LazyGridState(item, gone) }) {
        it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset
    }

/** The rows of a page by their names. */
@Stable
internal class KeptRows {
    private val rows = HashMap<String, KeptScroll<LazyListState>>()

    fun of(row: String): KeptScroll<LazyListState> = rows.getOrPut(row) { keptList() }
}
