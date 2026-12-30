package tv.own.owntv.ui.stage

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.mpx

/**
 * How a row of cards goes one step along: a short glide of what is already laid out, a press on the way sends it on
 * from where it is. At once while a key is held and where nothing moves. A spring, for the list asks this for its next
 * place at every frame anew, from where it stands.
 */
internal fun stepMove(): AnimationSpec<Float> =
    if (MotionPrefs.layerMs(STEP_MS) > 0) spring(stiffness = STEP_STIFF) else snap()

/** What has just been opened comes up a little to its place, as one ready layer; what is under it stands still. */
@Composable
internal fun Modifier.arrives(): Modifier {
    val left = remember { Animatable(if (MotionPrefs.layerMs(ARRIVE_MS) > 0) 1f else 0f) }
    LaunchedEffect(left) {
        if (left.value > 0f) left.animateTo(0f, tween(MotionPrefs.layerMs(ARRIVE_MS), easing = LinearOutSlowInEasing))
    }
    return graphicsLayer { translationY = left.value * ARRIVE_FROM.mpx.toPx() }
}

/** Most of the way in 60 ms, all of it in 150. */
private const val STEP_STIFF = 4_000f
private const val STEP_MS = 120
internal const val ARRIVE_MS = 140
internal const val ARRIVE_FROM = 28
