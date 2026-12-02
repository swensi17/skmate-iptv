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

/** [wholeRowsOnly] as a plain call, for files whose import block is not worth touching. */
fun wholeRows(base: Modifier, row: Dp, gap: Dp): Modifier = base.wholeRowsOnly(row, gap)
