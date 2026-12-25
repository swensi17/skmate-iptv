package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import tv.own.owntv.ui.theme.mpx

/** Wider than this part of the row, a value goes under its text: beside it the text stood in a column of syllables. */
private const val WIDEST_BESIDE = 0.4f

internal fun goesUnder(value: Int, row: Int): Boolean = value > row * WIDEST_BESIDE

/** A settings row's [text] with its [value] at the end of the line, or under it where they do not fit beside. */
@Suppress("FunctionNaming")
@Composable
internal fun BesideOrUnder(
    mayGoUnder: Boolean,
    modifier: Modifier = Modifier,
    text: @Composable () -> Unit,
    value: @Composable () -> Unit,
) {
    val gap = 18.mpx
    val lineGap = 8.mpx
    Layout(contents = listOf(text, value), modifier = modifier) { (texts, values), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val end = values.firstOrNull()?.measure(loose)?.takeIf { it.width > 0 }
        val width = constraints.maxWidth
        val under = end != null && mayGoUnder && goesUnder(end.width, width)
        val taken = if (end == null || under) 0 else end.width + gap.roundToPx()
        val line = texts.first().measure(loose.copy(maxWidth = (width - taken).coerceAtLeast(0)))
        if (under) {
            val top = line.height + lineGap.roundToPx()
            layout(width, top + (end?.height ?: 0)) {
                line.placeRelative(0, 0)
                end?.placeRelative(0, top)
            }
        } else {
            val height = maxOf(line.height, end?.height ?: 0)
            layout(width, height) {
                line.placeRelative(0, (height - line.height) / 2)
                end?.let { it.placeRelative(width - it.width, (height - it.height) / 2) }
            }
        }
    }
}
