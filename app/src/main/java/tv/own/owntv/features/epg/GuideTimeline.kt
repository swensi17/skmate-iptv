package tv.own.owntv.features.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.liveAccent
import tv.own.owntv.ui.theme.mpx

// The hours run left to right in every language; the channels stand at the start of the line, so in Arabic they are
// on the right of the hours. What marks a moment is placed from the left, what belongs to the channels from the start.

/** Where the tiles stop: past the hours' end on the way to the screen's edge, never over the channels. */
internal fun tilesEnd(width: Float, bleed: Float, direction: LayoutDirection): Float =
    if (direction == LayoutDirection.Ltr) width + bleed else width

/** The soft edge from left to right: solid where the channels are. */
internal fun softEdge(page: Color, direction: LayoutDirection): List<Color> {
    val clear = page.copy(alpha = 0f)
    return if (direction == LayoutDirection.Ltr) listOf(page, clear) else listOf(clear, page)
}

/** Where the tiles go under the channel column: one still gradient over them. */
@Suppress("FunctionNaming")
@Composable
internal fun GuideSoftEdge(modifier: Modifier = Modifier) {
    val colors = softEdge(LocalStagePalette.current.page, LocalLayoutDirection.current)
    Box(modifier.width(SOFT_EDGE.mpx).fillMaxHeight().background(Brush.horizontalGradient(colors)))
}

/** The now-line, 3 px with its glow, over every row. [modifier] is the hours' own place, [at] a moment's px in it. */
@Suppress("FunctionNaming")
@Composable
internal fun GuideNowLine(at: () -> Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxHeight(), contentAlignment = AbsoluteAlignment.TopLeft) {
        Box(
            Modifier
                .absoluteOffset { IntOffset((at() - LINE.mpx.toPx() / 2).roundToInt(), 0) }
                .width(LINE.mpx)
                .fillMaxHeight()
                .guideNowLine(liveAccent),
        )
    }
}

/** Shown only while the moment is among the hours on screen. */
internal fun Modifier.whileOnScreen(at: () -> Float): Modifier = graphicsLayer {
    alpha = if (at() in 0f..size.width) 1f else 0f
}

private const val SOFT_EDGE = 36
private const val LINE = 3
