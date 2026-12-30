package tv.own.owntv.features.mobile.kit

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.LocalStagePalette

/** Time [ms] of what a button opens or puts away: none in the light look. What a finger moves never asks this. */
internal fun buttonMs(ms: Int): Int = if (DevicePerf.lite) 0 else ms

/** A line one point thick along the top edge or, with [atTop] off, the bottom one: it parts a plate from what is behind it. */
@Composable
internal fun Modifier.edgeLine(atTop: Boolean): Modifier {
    val ink = LocalStagePalette.current.ink.copy(alpha = EDGE_LINE)
    return drawWithContent {
        drawContent()
        val thick = 1.dp.toPx()
        drawRect(ink, Offset(0f, if (atTop) 0f else size.height - thick), Size(size.width, thick))
    }
}

private const val EDGE_LINE = 0.16f
