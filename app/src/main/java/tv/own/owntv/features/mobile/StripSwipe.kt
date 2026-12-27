@file:Suppress("MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.SwipeRules
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.ui.theme.MotionPrefs

private const val OFF_SHARE = 0.35f
private const val MOVE_MS = 200
private val Lift = 28.dp
private val Flick = 450.dp

/** The strip of the player under a finger: [aside] is how far it was taken to a side, in pixels. */
@Stable
internal class StripMotion(
    private val scope: CoroutineScope,
    private val feel: (MobileHaptics) -> Unit,
    private val lift: Float,
    private val flick: Float,
    private val playback: MobilePlayback,
) {
    var aside by mutableFloatStateOf(0f)
        private set
    private var down = 0f
    private var width by mutableFloatStateOf(0f)
    private var armed = false
    private var leaving = false
    private var job: Job? = null
    val alpha: Float get() = if (width <= 0f) 1f else 1f - (abs(aside) / width).coerceIn(0f, 1f)

    fun measured(px: Int) {
        width = px.toFloat()
    }

    fun grab() {
        if (!leaving) job?.cancel()
        down = 0f
    }

    fun drag(by: Float) {
        if (leaving) return
        aside += by
        val there = abs(aside) >= width * OFF_SHARE
        if (there && !armed) feel(MobileHaptics.PRESS)
        armed = there
    }

    fun letGo(velocity: Float) {
        if (leaving) return
        val way = SwipeRules.turn(aside, velocity, width * OFF_SHARE, flick)
        leaving = way != 0
        job = scope.launch {
            animate(aside, way * width, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PLAYER, MOVE_MS))) { v, _ -> aside = v }
            if (way != 0) playback.close()
        }
    }

    fun lift(by: Float) {
        down += by
    }

    fun lifted(velocity: Float) {
        val way = SwipeRules.turn(down, velocity, lift, flick)
        down = 0f
        if (way == 0 || leaving) return
        feel(MobileHaptics.PRESS)
        if (way < 0) playback.restore() else playback.close()
    }
}

@Composable
internal fun rememberStripMotion(playback: MobilePlayback): StripMotion {
    val scope = rememberCoroutineScope()
    val feel = rememberTouch()
    val density = LocalDensity.current
    return remember(playback, feel, density) { with(density) { StripMotion(scope, feel, Lift.toPx(), Flick.toPx(), playback) } }
}

/** The two ways a finger takes the strip. It stands around what moves, see [StripMotion.aside]. */
@Composable
internal fun Modifier.stripTouch(motion: StripMotion): Modifier = onSizeChanged { motion.measured(it.width) }
    .draggable(
        rememberDraggableState(motion::drag), Orientation.Horizontal, onDragStarted = { motion.grab() }, onDragStopped = { motion.letGo(it) },
    )
    .draggable(
        rememberDraggableState(motion::lift), Orientation.Vertical, onDragStarted = { motion.grab() }, onDragStopped = { motion.lifted(it) },
    )
