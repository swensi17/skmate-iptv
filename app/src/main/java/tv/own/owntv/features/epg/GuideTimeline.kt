package tv.own.owntv.features.epg

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import tv.own.owntv.ui.stage.roomFor
import tv.own.owntv.ui.theme.liveAccent
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp

// The hours run left to right in every language; the channels stand at the start of the line, so in Arabic they are
// on the right of the hours. What marks a moment is placed from the left, what belongs to the channels from the start.

/** A tile begins at the hours' left edge at the earliest, its corner round: it used to run on under a strip of page. */
internal fun tileFrom(x: Float): Float = x.coerceAtLeast(0f)

/** Where the tiles stop: past the hours' end on the way to the screen's edge, never over the channels. */
internal fun tilesEnd(width: Float, bleed: Float, direction: LayoutDirection): Float =
    if (direction == LayoutDirection.Ltr) width + bleed else width

/** The guide's rows are all as high as this. */
@Composable
@ReadOnlyComposable
internal fun guideRowHeight(): Dp = roomFor(GuideGridDefaults.RowHeight, 22.mpxSp)

/** The now-line, over every row. [modifier] is the hours' own place, [at] a moment's px in it; drawn only among them. */
@Suppress("FunctionNaming")
@Composable
internal fun GuideNowLine(at: () -> Float, modifier: Modifier = Modifier) {
    val color = liveAccent
    Spacer(
        modifier.fillMaxHeight().drawBehind {
            val x = at()
            if (x !in 0f..size.width) return@drawBehind
            val wide = LINE.mpx.toPx()
            val from = Offset((x - wide / 2f).roundToInt().toFloat(), 0f)
            drawRoundRect(color, from, Size(wide, size.height), CornerRadius(wide / 2f))
        },
    )
}

private const val LINE = 3
