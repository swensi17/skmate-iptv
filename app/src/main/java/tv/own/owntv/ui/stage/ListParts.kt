package tv.own.owntv.ui.stage

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** The app's vertical list: a LazyColumn that at rest shows only whole rows ([restWhole]). */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun ListColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit,
) {
    val rows = remember(state) {
        {
            val info = state.layoutInfo
            info.visibleItemsInfo.map {
                val top = (it.offset - info.viewportStartOffset).toFloat()
                Strip(top, top + it.size)
            }
        }
    }
    val moves = remember(state) { { state.isScrollInProgress } }
    WithRowRoom(verticalArrangement) {
        LazyColumn(
            modifier = modifier.restWhole(moves, rows),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}

/** The app's vertical grid, whole rows of tiles only, as [ListColumn]. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun ListGrid(
    columns: GridCells,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: LazyGridScope.() -> Unit,
) {
    val rows = remember(state) {
        {
            val info = state.layoutInfo
            info.visibleItemsInfo.map {
                val top = (it.offset.y - info.viewportStartOffset).toFloat()
                Strip(top, top + it.size.height)
            }
        }
    }
    val moves = remember(state) { { state.isScrollInProgress } }
    WithRowRoom(verticalArrangement) {
        LazyVerticalGrid(
            columns = columns,
            modifier = modifier.restWhole(moves, rows),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalArrangement = horizontalArrangement,
            content = content,
        )
    }
}

/** verticalScroll for a column whose rows and texts ([wholePart]) are, at rest, shown whole. */
@Composable
internal fun Modifier.listScroll(state: ScrollState): Modifier {
    val moves = remember(state) {
        {
            // Both are read, so that a step of the list and a change of its rows draw it anew.
            state.value > state.maxValue || state.isScrollInProgress
        }
    }
    return restWhole(moves, null).verticalScroll(state)
}

/** The list's own gap is part of the room its edge scrolling keeps, or the next row stood cut by just that gap. */
@Suppress("FunctionNaming")
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WithRowRoom(arrangement: Arrangement.Vertical, list: @Composable () -> Unit) {
    val spec = LocalBringIntoViewSpec.current
    if (spec !is EdgeScroll) {
        list()
    } else {
        val gap = with(LocalDensity.current) { arrangement.spacing.toPx() }
        CompositionLocalProvider(LocalBringIntoViewSpec provides remember(gap, spec) { spec.over(gap) }, list)
    }
}

/**
 * Scrolls only as far as the focused item needs, plus one row of room (the TV default pins it a third down). [gap]:
 * what stands between two rows. [even]: every row is as high as the others and the list is a whole number of them, so
 * it always stops on a row: where three do not fit, there is no room to keep, and half a row of it hid two.
 */
internal class EdgeScroll(private val gap: Float = 0f, private val even: Boolean = false) : BringIntoViewSpec {
    fun over(gap: Float) = EdgeScroll(gap, even)

    /** How much is kept in sight past the focused row. */
    fun room(size: Float, containerSize: Float): Float {
        val row = size + gap
        val free = (containerSize - size).coerceAtLeast(0f) / 2f
        return if (even) row.takeIf { it <= free + 1f } ?: 0f else row.coerceAtMost(free)
    }

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // One row of room kept ahead of the highlight, so the next row is already laid out: a held
        // ▲/▼ otherwise outran the list at the edge and stopped.
        val room = room(size, containerSize)
        val lead = offset - room
        val trailing = offset + size + room - containerSize
        return when {
            lead >= 0f && trailing <= 0f -> 0f
            lead < 0f || size > containerSize -> lead
            else -> trailing
        }
    }
}
