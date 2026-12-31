package tv.own.owntv.ui.stage

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import tv.own.owntv.ui.theme.MotionPrefs

/** The row is drawn chosen before the focus is on it, in a list that opens: its bar is there from the first frame. */
internal val LocalLitAhead = compositionLocalOf { false }

/**
 * The bar under the row that has the focus. It opens out of the row's middle in a layer of its own: neither the row nor
 * the list is drawn anew for it, and it is dense enough for the words on it from the first frame. The row left behind
 * drops its bar at once, so two are never lit. In the light look it stands at once: opening it made a step down a list
 * three quarters dearer on two small cores.
 */
@Suppress("FunctionNaming")
@Composable
internal fun BoxScope.FocusBar(color: Color) {
    val time = MotionPrefs.dur(FOCUS_BAR_MS)
    val isAhead = LocalLitAhead.current
    val at = remember { Animatable(if (time > 0 && !isAhead) 0f else 1f) }
    LaunchedEffect(at) { if (at.value < 1f) at.animateTo(1f, tween(time, easing = LinearOutSlowInEasing)) }
    Box(
        Modifier.matchParentSize()
            .graphicsLayer {
                scaleX = grownFrom(BAR_WIDE, at.value)
                scaleY = grownFrom(BAR_TALL, at.value)
                alpha = grownFrom(BAR_INK, at.value)
            }
            .background(color, FocusBarShape),
    )
}

private fun grownFrom(start: Float, at: Float): Float = start + (1f - start) * at

internal const val FOCUS_BAR_MS = 110
private const val BAR_WIDE = 0.94f
private const val BAR_TALL = 0.8f
private const val BAR_INK = 0.7f
