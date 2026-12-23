package tv.own.owntv.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.ui.theme.mpx

/** The end of a row stops the key that would leave it. In Arabic the first item stands at the right. */
internal fun leavesRow(key: Key, first: Boolean, last: Boolean, direction: LayoutDirection): Boolean =
    when (key.horizontalDirection(direction)) {
        HorizontalDirection.START -> first
        HorizontalDirection.END -> last
        null -> false
    }

/**
 * Where the middle of a row starts: at the centre, moved aside when an end part is in its way; null when the three do
 * not fit on one line.
 */
internal fun middleAt(width: Int, start: Int, middle: Int, end: Int, gap: Int): Int? {
    val from = if (start > 0) start + gap else 0
    val to = width - middle - (if (end > 0) end + gap else 0)
    return if (to < from) null else ((width - middle) / 2).coerceIn(from, to)
}

/** Whether a title after the times keeps a readable width on their line, or goes to a line of its own. */
internal fun sharesLine(width: Int, times: Int, gap: Int, least: Int): Boolean =
    times == 0 || width - times - gap >= least

/** A start, a middle and an end part on one line, or in a narrow window the middle above the two others. */
@Composable
internal fun threePartRow(line: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { parts, limits ->
        val gap = PART_GAP.mpx.roundToPx()
        val lineH = line.roundToPx()
        val width = limits.maxWidth
        val loose = limits.copy(minWidth = 0, minHeight = 0)
        val middle = parts[1].measure(loose)
        val end = parts[2].measure(loose)
        val start = parts[0].measure(loose.copy(maxWidth = (width - end.width - gap).coerceAtLeast(0)))
        val x = middleAt(width, start.width, middle.width, end.width, gap)
        layout(width, if (x == null) lineH * 2 else lineH) {
            val under = if (x == null) lineH else 0
            middle.placeRelative(x ?: ((width - middle.width) / 2), (lineH - middle.height) / 2)
            start.placeRelative(0, under + (lineH - start.height) / 2)
            end.placeRelative(width - end.width, under + (lineH - end.height) / 2)
        }
    }
}

/** The times and the title after them on one line; in a narrow window the title goes under the times. */
@Composable
internal fun timesAndTitle(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { parts, limits ->
        val gap = TITLE_GAP.mpx.roundToPx()
        val width = limits.maxWidth
        val loose = limits.copy(minWidth = 0, minHeight = 0)
        val times = parts[0].measure(loose)
        val beside = sharesLine(width, times.width, gap, TITLE_LEAST.mpx.roundToPx())
        val x = if (beside && times.width > 0) times.width + gap else 0
        val title = parts[1].measure(loose.copy(maxWidth = width - x))
        val height = if (beside) maxOf(times.height, title.height) else times.height + title.height
        layout(width, height) {
            times.placeRelative(0, if (beside) Alignment.CenterVertically.align(times.height, height) else 0)
            title.placeRelative(x, if (beside) Alignment.CenterVertically.align(title.height, height) else times.height)
        }
    }
}

/** True when [count] tiles of at least [least] do not fit across the window (a phone upright, a split screen). */
@Composable
internal fun tilesOverflow(count: Int, least: Dp): Boolean {
    val windowPx = LocalConfiguration.current.screenWidthDp * LocalResources.current.displayMetrics.density
    val window = with(LocalDensity.current) { windowPx.toDp() }
    return least * count > window - SIDE_PADDING.dp
}

/** Tiles that do not fit run sideways. */
@Composable
internal fun Modifier.runsSideways(on: Boolean): Modifier = if (on) horizontalScroll(rememberScrollState()) else this

/** The failure screen in a low window: it scrolls, and focus on its button brings the button into view. */
@Composable
internal fun Modifier.failureScroll(): Modifier = verticalScroll(rememberScrollState())

/** A readout as wide as its text needs: larger text gets a wider card, not more lines. */
@Composable
internal fun Modifier.widthForText(min: Dp, max: Dp): Modifier =
    widthIn(min = min, max = max * LocalDensity.current.fontScale.coerceAtLeast(1f))

private const val PART_GAP = 20
private const val TITLE_GAP = 16
private const val TITLE_LEAST = 240

/** The player's padding on both sides of its tiles. */
private const val SIDE_PADDING = 88
