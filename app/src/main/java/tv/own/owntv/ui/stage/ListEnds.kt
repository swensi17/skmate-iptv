package tv.own.owntv.ui.stage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import tv.own.owntv.device.Device
import tv.own.owntv.device.DeviceKind
import tv.own.owntv.ui.theme.mpx

/** What a list leaves free over its first row and under its last one: no empty strip below the last item. */
val ListFoot: Dp = 12.mpx

/** The height a list's rows have to fill, known once the list is measured; 0 until then or where it has no end. */
@Stable
internal class ListRoom(px: Int = 0, val gap: Int = 0) {
    var px by mutableIntStateOf(px)
}

/** Of the list these rows stand in; null outside one. */
internal val LocalListRoom = compositionLocalOf<ListRoom?> { null }

/** For a column the size of [height] whose rows stand in a [ListEnd] with its edges free. */
@Composable
internal fun rememberListRoom(height: Dp): ListRoom {
    val px = with(LocalDensity.current) { height.roundToPx() - ListFoot.roundToPx() * 2 }
    return remember(px) { ListRoom(px.coerceAtLeast(0)) }
}

/** Tells [room] how high the list is, less the [edges] it keeps free. */
internal fun Modifier.measuresRoom(room: ListRoom, edges: Int): Modifier = layout { list, limits ->
    room.px = if (limits.hasBoundedHeight) (limits.maxHeight - edges).coerceAtLeast(0) else 0
    val placed = list.measure(limits)
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

/**
 * [usual] or slightly more, so that a whole number of rows fills the list: the last one stands at its foot and the
 * first in sight right under the heading, with neither a cut row nor a hole there. A list of less than [fewest] rows
 * keeps them as they are; so does a phone, where a list is held by its rows and stops anywhere.
 */
@Composable
internal fun fittedRow(usual: Dp, fewest: Int = FEWEST_ROWS): Dp {
    val room = LocalListRoom.current
    if (room == null || Device.kind == DeviceKind.PHONE) return usual
    return with(LocalDensity.current) { fittedRow(room.px, usual.roundToPx(), room.gap, fewest).toDp() }
}

/** The same in pixels. */
internal fun fittedRow(room: Int, usual: Int, gap: Int, fewest: Int = FEWEST_ROWS): Int {
    if (usual <= 0) return usual
    val rows = (room + gap) / (usual + gap)
    return if (rows < fewest.coerceAtLeast(1)) usual else rowHeightFor(rows, room, gap)
}

/**
 * How far each of a column's [sizes] moves down so that its end shows whole rows from edge to edge: what the last ones
 * leave of the [window] goes evenly between them. Nothing moves where all fit, or where a gap would exceed [most].
 */
internal fun endShifts(sizes: IntArray, gap: Int, window: Int, most: Int): IntArray {
    val shifts = IntArray(sizes.size)
    var first = sizes.size
    var used = -gap
    while (first > 0 && used + gap + sizes[first - 1] <= window) used += gap + sizes[--first]
    val between = sizes.size - first - 1
    val left = window - used
    if (first == 0 || between < 1 || left > most * between) return shifts
    for (i in first + 1 until sizes.size) shifts[i] = left * (i - first) / between
    return shifts
}

/**
 * The end of a scrolling column: [ListFoot] over and under its rows (none with [bare], in a card its rows reach to the
 * edges of), and the rows it ends with spread to fill its window ([endShifts]). It is the column's arrangement too.
 */
@Stable
internal class ListEnd(private val gap: Dp, private val bare: Boolean) : Arrangement.Vertical {
    override val spacing: Dp get() = gap
    private val foot: Dp get() = if (bare) 0.dp else ListFoot
    private var window by mutableIntStateOf(0)
    private var grown = 0

    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val between = gap.roundToPx()
        val most = if (Device.kind == DeviceKind.PHONE) 0 else MOST_SPREAD.mpx.roundToPx()
        val shifts = endShifts(sizes, between, window, most)
        var top = 0
        sizes.forEachIndexed { i, size ->
            outPositions[i] = top + shifts[i]
            top += size + between
        }
        grown = shifts.lastOrNull() ?: 0
    }

    /** Before the scrolling: the window the rows are seen through. */
    val outside: Modifier = Modifier.layout { list, limits ->
        window = if (limits.hasBoundedHeight) (limits.maxHeight - foot.roundToPx() * 2).coerceAtLeast(0) else 0
        val placed = list.measure(limits)
        layout(placed.width, placed.height) { placed.place(0, 0) }
    }

    /** After it: the edges, and the room for the rows moved down. */
    val inside: Modifier = Modifier.padding(top = foot, bottom = foot).layout { rows, limits ->
        // Read here, so that another window lays the rows out anew.
        val seen = window
        val placed = rows.measure(limits.copy(minHeight = limits.minHeight.coerceAtMost(seen)))
        layout(placed.width, placed.height + grown) { placed.place(IntOffset.Zero) }
    }
}

@Composable
internal fun rememberListEnd(gap: Dp = 0.dp, bare: Boolean = false): ListEnd =
    remember(gap, bare) { ListEnd(gap, bare) }

/** In a list of fewer rows each would grow too much. */
private const val FEWEST_ROWS = 5
private const val MOST_SPREAD = 14
