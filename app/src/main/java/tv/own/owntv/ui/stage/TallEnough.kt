package tv.own.owntv.ui.stage

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/** Below this the page's text would stop being readable from a sofa. */
private const val SMALLEST = 0.6f

/** How much smaller a page is drawn so that [needed] of its height fits into [available]; never larger. */
internal fun fitScale(available: Float, needed: Float): Float =
    if (needed <= 0f || available <= 0f) 1f else (available / needed).coerceIn(SMALLEST, 1f)

/**
 * For a page whose header has a fixed height: with less than [needed] on screen (a large zoom, a phone on its side)
 * the whole page is drawn a little smaller, so what comes under the header keeps its room.
 */
@Composable
internal fun tallEnough(modifier: Modifier, needed: Dp, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val fitted = density.density * fitScale(maxHeight.value, needed.value)
        CompositionLocalProvider(LocalDensity provides Density(fitted, density.fontScale), content = content)
    }
}
