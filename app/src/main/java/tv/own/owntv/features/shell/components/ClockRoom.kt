package tv.own.owntv.features.shell.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.ui.theme.mpx

/** Where the shell's clock and weather stand, so that a line of text beside them ends before them. */
private object ClockRoom {
    var bounds by mutableStateOf(Rect.Zero)
}

/** On the clock itself. */
@Composable
internal fun Modifier.marksClock(): Modifier {
    DisposableEffect(Unit) { onDispose { ClockRoom.bounds = Rect.Zero } }
    return onGloballyPositioned { ClockRoom.bounds = it.boundsInRoot() }
}

/** On a line across the page's top: with a large font the clock grows down to it, and the line is shortened there. */
@Composable
internal fun Modifier.clearOfClock(): Modifier {
    var own by remember { mutableStateOf(Rect.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val end = with(LocalDensity.current) { clockOverlap(own, ClockRoom.bounds, rtl, GAP.mpx.toPx()).toDp() }
    return onGloballyPositioned { own = it.boundsInRoot() }.padding(end = end)
}

/** How much of [line]'s end the [clock] stands on, the [gap] before it included; 0 when they do not meet. */
internal fun clockOverlap(line: Rect, clock: Rect, rtl: Boolean, gap: Float): Float = when {
    clock.isEmpty || !line.overlaps(clock) -> 0f
    rtl -> clock.right + gap - line.left
    else -> line.right + gap - clock.left
}.coerceIn(0f, line.width.coerceAtLeast(0f))

private const val GAP = 24
