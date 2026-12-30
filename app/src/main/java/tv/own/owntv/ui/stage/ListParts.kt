package tv.own.owntv.ui.stage

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The app's vertical list: a LazyColumn that starts with a whole row, the next one peeking in below ([restWhole]).
 * [large]: its items are sections of a page, as high as the screen, and one is not left out for its cut edge: only the
 * texts and rows marked in it ([wholePart]) are.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun ListColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    large: Boolean = false,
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
    val moves = remember(state) {
        {
            // The places of the rows are read too, so that a step of a list of large items draws it anew.
            state.layoutInfo.totalItemsCount < 0 || state.isScrollInProgress
        }
    }
    WithRowRoom(verticalArrangement, contentPadding) { measured ->
        LazyColumn(
            modifier = modifier.then(measured).restWhole(moves, rows.takeUnless { large }),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}

/** The app's vertical grid, its edges as those of [ListColumn]. */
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
    val steps = rememberGridSteps(state, verticalArrangement, contentPadding)
    WithRowRoom(verticalArrangement, contentPadding, steps?.first) { measured ->
        LazyVerticalGrid(
            columns = columns,
            modifier = modifier.then(measured).restWhole(moves, rows),
            state = state,
            contentPadding = steps?.second ?: contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalArrangement = horizontalArrangement,
            content = content,
        )
    }
}

/**
 * verticalScroll for a column whose rows and texts ([wholePart]) the top edge does not cut at rest. [end]: how the
 * column ends, the column's arrangement as well; it brings the free edge over and under the rows with it.
 */
@Composable
internal fun Modifier.listScroll(state: ScrollState, end: ListEnd? = null): Modifier {
    val moves = remember(state) {
        {
            // Both are read, so that a step of the list and a change of its rows draw it anew.
            state.value > state.maxValue || state.isScrollInProgress
        }
    }
    return then(end?.outside ?: Modifier).restWhole(moves, null).verticalScroll(state).then(end?.inside ?: Modifier)
}

/**
 * The list's own gap is part of the room its edge scrolling keeps, or the next row stood cut by just that gap. [list]
 * takes the modifier that tells its rows how high it is ([fittedRow]).
 */
@Suppress("FunctionNaming")
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WithRowRoom(
    arrangement: Arrangement.Vertical,
    edges: PaddingValues,
    steps: GridScroll? = null,
    list: @Composable (Modifier) -> Unit,
) {
    val spec = LocalBringIntoViewSpec.current
    val density = LocalDensity.current
    val gap = with(density) { arrangement.spacing.toPx() }
    val free = with(density) { (edges.calculateTopPadding() + edges.calculateBottomPadding()).roundToPx() }
    val room = remember(gap) { ListRoom(gap = gap.roundToInt()) }
    val measured = remember(room, free) { Modifier.measuresRoom(room, free) }
    if (spec !is EdgeScroll) {
        CompositionLocalProvider(LocalListRoom provides room) { list(measured) }
    } else {
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides (steps ?: remember(gap, spec) { spec.over(gap) }),
            LocalListRoom provides room,
        ) { list(measured) }
    }
}

/**
 * How a grid that keeps to its edges scrolls, and its padding with the foot that lets its last row stop on a step too;
 * null for a grid that scrolls another way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberGridSteps(
    state: LazyGridState,
    arrangement: Arrangement.Vertical,
    edges: PaddingValues,
): Pair<GridScroll, PaddingValues>? {
    if (LocalBringIntoViewSpec.current !is EdgeScroll) return null
    val density = LocalDensity.current
    val steps = with(density) {
        val lead = edges.calculateTopPadding().roundToPx()
        val gap = arrangement.spacing.roundToPx()
        remember(state, lead, gap) { GridScroll(lead.toFloat(), gap.toFloat(), state::tallest) { state.unevenRows() } }
    }
    val free by remember(state, steps) {
        derivedStateOf {
            val info = state.layoutInfo
            steps.foot(state.tallest(), info.viewportSize.height.toFloat()).roundToInt()
        }
    }
    val direction = LocalLayoutDirection.current
    val foot = maxOf(edges.calculateBottomPadding(), with(density) { free.toDp() })
    val padding = PaddingValues(
        edges.calculateStartPadding(direction), edges.calculateTopPadding(), edges.calculateEndPadding(direction), foot,
    )
    return steps to padding
}

/** A row is as high as the highest card in it: one with no line under its name is lower than its neighbours. */
private fun LazyGridState.tallest(): Float =
    layoutInfo.visibleItemsInfo.maxOfOrNull { it.size.height }?.toFloat() ?: 0f

/** The rows in sight when one of them takes the whole width of a grid of several columns; else none. */
private fun LazyGridState.unevenRows(): List<Strip> {
    val info = layoutInfo
    val items = info.visibleItemsInfo
    if (info.maxSpan < 2 || items.none { it.size.width * 2 > info.viewportSize.width }) return emptyList()
    return items.map {
        val top = (it.offset.y - info.viewportStartOffset).toFloat()
        Strip(top, top + it.size.height)
    }.distinct()
}

/**
 * Scrolls a grid by whole rows. Its cards are half the screen high: moved only as far as the focused one needs, a row
 * was left cut by the top edge, and since a cut row is not drawn ([restWhole]) a big hole stood in its place. [lead]
 * is the padding over the first row, [gap] what stands between two, [tall] how high a row is. [uneven]: the rows in
 * sight where they are not all of one height, as a row of posters with its heading over the cards of the grid.
 */
internal class GridScroll(
    private val lead: Float,
    private val gap: Float,
    private val tall: () -> Float = { 0f },
    private val uneven: () -> List<Strip> = { emptyList() },
) : BringIntoViewSpec {
    /** How many whole rows of [size] the window holds. */
    private fun whole(size: Float, container: Float): Int =
        ((container - lead + gap + 1f) / (size + gap)).toInt().coerceAtLeast(1)

    /** What is left under the last whole row. */
    fun foot(size: Float, container: Float): Float {
        if (size <= 0f || container <= 0f) return 0f
        return (container - lead + gap - whole(size, container) * (size + gap)).coerceAtLeast(0f)
    }

    /**
     * Steps of one height left a higher row cut by its heading, and the whole of it was not drawn. Here the list stops
     * with the nearest row on top that leaves the row of the cursor whole.
     */
    private fun toRow(rows: List<Strip>, offset: Float, size: Float, container: Float): Float {
        val own = rows.firstOrNull { it.top <= offset + 1f && it.bottom >= offset + size - 1f }
            ?: Strip(offset, offset + size)
        val top = rows.map { it.top }
            .filter { it < own.top && lead + own.bottom - it <= container + 1f }
            .plus(own.top)
            .minBy { abs(it - lead) }
        return top - lead
    }

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val shelves = uneven()
        if (shelves.isNotEmpty()) return toRow(shelves, offset, size, containerSize).takeIf { abs(it) > 1f } ?: 0f
        val high = maxOf(size, tall())
        val step = high + gap
        val rows = whole(high, containerSize)
        // With three rows or more one is kept ahead of the cursor: a held key outran the list at its edge.
        val ahead = if (rows > 2) 1 else 0
        val row = floor((offset - lead) / step + ON_STEP).toInt().coerceIn(ahead, rows - 1 - ahead)
        val distance = offset - (lead + row * step)
        return if (abs(distance) <= 1f) 0f else distance
    }

    private companion object {
        /** Rounding does not make a row that stands on its place one place higher. */
        const val ON_STEP = 0.02f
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

/**
 * Along a row of cards: only as far as the focused one needs to stand inside the free edges, [before] and [after]. A
 * row takes the rule of the list it stands in otherwise, and that of a list going down moves it by jumps.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberAlongRow(before: Dp, after: Dp): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(before, after, density) { with(density) { AlongRow(before.toPx(), after.toPx()) } }
}

/** Keeps the card inside the free edges of the row. */
@OptIn(ExperimentalFoundationApi::class)
internal class AlongRow(private val before: Float, private val after: Float) : BringIntoViewSpec {
    @Suppress("OVERRIDE_DEPRECATION")
    override val scrollAnimationSpec: AnimationSpec<Float> get() = stepMove()

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val leading = offset - before
        val trailing = offset + size - (containerSize - after)
        return when {
            leading >= 0f && trailing <= 0f -> 0f
            leading < 0f || size > containerSize - before - after -> leading
            else -> trailing
        }
    }
}
