package tv.own.owntv.ui.stage

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/** A list's height cut down to a whole number of rows, so no row shows half-cut at the bottom. */
fun Modifier.wholeRowsOnly(row: Dp, gap: Dp): Modifier = this.layout { measurable, c ->
    val gapPx = gap.roundToPx()
    val step = row.roundToPx() + gapPx
    val max = c.maxHeight
    val fit = if (max == Constraints.Infinity || step <= 0) {
        max
    } else {
        val rows = ((max + gapPx) / step).coerceAtLeast(1)
        (rows * step - gapPx).coerceAtMost(max)
    }
    val p = measurable.measure(c.copy(minHeight = fit.coerceAtMost(c.maxHeight), maxHeight = fit))
    layout(p.width, p.height) { p.place(0, 0) }
}

/**
 * How high a row is, in pixels, for exactly [rows] of them to fit [available] with [gap] between. Rounded down:
 * half a pixel more in each row took the last one off the screen.
 */
internal fun rowHeightFor(rows: Int, available: Int, gap: Int): Int = (available + gap) / rows - gap

/** [wholeRowsOnly] as a plain call, for files whose import block is not worth touching. */
fun wholeRows(base: Modifier, row: Dp, gap: Dp): Modifier = base.wholeRowsOnly(row, gap)
