package tv.own.owntv.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * The content of a page comes in: a few pixels from the end and out of half ink, anew for every [page]. It is in place
 * and takes the keys from the first frame; the ground under it is solid and stands still. The frame that builds the
 * page passes first, so that the motion is not the one to drop it.
 */
@Composable
internal fun Modifier.arrives(page: Any): Modifier {
    val time = MotionPrefs.layerMs(ARRIVAL_MS)
    val at = remember(page) { Animatable(if (time > 0) 0f else 1f) }
    LaunchedEffect(at) {
        if (at.value == 1f) return@LaunchedEffect
        withFrameNanos { }
        at.animateTo(1f, tween(time, easing = LinearOutSlowInEasing))
    }
    val end = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    return graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = ARRIVAL_INK + (1f - ARRIVAL_INK) * at.value
        translationX = (1f - at.value) * end * ARRIVAL_SHIFT.mpx.toPx()
    }
}

internal const val ARRIVAL_MS = 140
private const val ARRIVAL_INK = 0.5f
private const val ARRIVAL_SHIFT = 32
