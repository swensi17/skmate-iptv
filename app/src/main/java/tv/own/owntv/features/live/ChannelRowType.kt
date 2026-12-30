package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.stage.fittedRow
import tv.own.owntv.ui.stage.rowHeightFor
import tv.own.owntv.ui.theme.ChannelViewPrefs
import tv.own.owntv.ui.theme.mpx

/*
 * The channel row's type and height, one for the channels screen and the list over the player: the number of channels
 * on screen changed the first list only, and the second kept its own sizes.
 */

/** The sizes and weights of a row's two lines: the channel's name and what is on. */
internal data class ChannelRowType(val name: Int, val nameWeight: Int, val programme: Int, val programmeWeight: Int)

/**
 * The large line is the channel, or, where the viewer asked for it ([programmeFirst]), the programme: they trade sizes,
 * so the row's height stays. A row [withProgramme] false has one line, and that one is large either way.
 */
internal fun channelRowType(programmeFirst: Boolean, withProgramme: Boolean): ChannelRowType =
    if (programmeFirst && withProgramme) {
        ChannelRowType(ROW_SMALL_TEXT, ROW_PLAIN, ROW_LARGE_TEXT, ROW_BOLD)
    } else {
        ChannelRowType(ROW_LARGE_TEXT, ROW_BOLD, ROW_SMALL_TEXT, ROW_PLAIN)
    }

/**
 * The row's height for the chosen number of channels in [room]; null keeps the usual row. [overPlayer]: that list
 * has no tiles, and the number chosen for them is its rows.
 */
@Composable
internal fun chosenRowHeight(room: Dp, gap: Dp, overPlayer: Boolean = false): Dp? {
    val saved = ChannelViewPrefs.mode
    val mode = if (overPlayer && saved == ChannelViewPrefs.TILES) ChannelViewPrefs.LIST else saved
    val rows = chosenRows(mode, ChannelViewPrefs.rows)
    if (rows == 0) return null
    val height = with(LocalDensity.current) { rowHeightFor(rows, room.toPx().toInt(), gap.roundToPx()).toDp() }
    return height.coerceAtLeast(MIN_ROW_HEIGHT.mpx)
}

/** The usual row in a list of [room]: slightly more than its own height, so that whole rows fill the list. */
@Composable
internal fun usualRowHeight(room: Dp, gap: Dp): Dp {
    val usual = channelRowHeight()
    return with(LocalDensity.current) {
        fittedRow(room.toPx().toInt(), usual.roundToPx(), gap.roundToPx()).toDp()
    }
}

/** How many rows a list shows at once; 0 for as many as fit. Tiles count tiles, not rows. */
internal fun chosenRows(mode: Int, rows: Int): Int = when {
    mode == ChannelViewPrefs.TILES -> 0
    rows > 0 -> rows
    mode == ChannelViewPrefs.COMPACT -> COMPACT_ROWS
    else -> 0
}

/** The height the list over the player gives its rows, when it is a chosen one. */
internal val LocalChosenRowHeight = compositionLocalOf<Dp?> { null }

/** How a row fits its set height, and how much its logo and type shrink or grow with it. */
internal class ChannelRowScale(val content: Float, val text: Float, val programme: Boolean)

@Composable
internal fun channelRowScale(height: Dp?): ChannelRowScale {
    if (height == null) return ChannelRowScale(1f, 1f, programme = true)
    val content = (height.value / ROW_USUAL_HEIGHT.mpx.value).coerceIn(ROW_SCALE_MIN, ROW_SCALE_MOST)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val fit = ChannelRowFit.fit(height.value / 1.mpx.value, ROW_LARGE_TEXT, ROW_SMALL_TEXT, content, fontScale)
    return ChannelRowScale(content, fit.scale, fit.programme)
}

/** Large enough to read from the sofa; the row's height leaves room for both lines. */
internal const val ROW_LARGE_TEXT = 26
internal const val ROW_SMALL_TEXT = 20
internal const val ROW_USUAL_HEIGHT = 92
private const val ROW_BOLD = 700
private const val ROW_PLAIN = 400

private const val ROW_SCALE_MIN = 0.45f
private const val ROW_SCALE_MOST = 1.2f
private const val COMPACT_ROWS = 10

/** No row is lower, in design pixels: where that many do not fit, the list shows fewer. */
internal const val MIN_ROW_HEIGHT = 30
