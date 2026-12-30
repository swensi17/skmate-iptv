@file:Suppress("MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.SwipeRules
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.features.mobile.player.FILM_RATIO
import tv.own.owntv.features.mobile.player.Spot
import tv.own.owntv.ui.theme.MotionPrefs

private const val OFF_SHARE = 0.35f
private const val MOVE_MS = 200
private const val SINK_MS = 260
private val Lift = 28.dp
private val Flick = 450.dp

/**
 * The strip of the player under a finger: [aside] is how far it was taken to a side, in pixels, and [sunk] how much
 * of it has gone down behind the sections.
 */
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
    var sunk by mutableFloatStateOf(0f)
        private set
    private var down = 0f
    private var tall by mutableFloatStateOf(0f)
    private var width by mutableFloatStateOf(0f)
    private var armed = false
    var leaving by mutableStateOf(false)
        private set
    private var job: Job? = null
    val alpha: Float get() = (1f - sunk) * if (width <= 0f) 1f else 1f - (abs(aside) / width).coerceIn(0f, 1f)

    /** How far the strip is from its place. */
    val offset: Offset get() = Offset(aside, sunk * tall)

    fun measured(size: IntSize) {
        width = size.width.toFloat()
        tall = size.height.toFloat()
    }

    /**
     * The picture that stands at [spot] in the strip, taken along. Going down it grows smaller: a video is not clipped,
     * it would lie over the sections.
     */
    fun carries(spot: Spot): Spot {
        val height = spot.span / FILM_RATIO
        return spot.copy(x = spot.x + aside, y = spot.y + sunk * (tall - height / 2), span = spot.span * (1f - sunk))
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
        val opened = playback.opened
        job = scope.launch {
            animate(aside, way * width, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PLAYER, MOVE_MS))) { v, _ -> aside = v }
            if (way != 0) gone(opened) else sink(0f, MOVE_MS)
        }
    }

    /** Down behind the sections, and only then the sound stops. */
    fun close() {
        if (leaving) return
        leaving = true
        job?.cancel()
        val opened = playback.opened
        job = scope.launch {
            sink(1f, SINK_MS)
            gone(opened)
        }
    }

    private suspend fun sink(to: Float, ms: Int) =
        animate(sunk, to, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PLAYER, ms), easing = FastOutSlowInEasing)) { v, _ -> sunk = v }

    /** Opened again on its way out, the player stays. */
    private fun gone(opened: Int) {
        if (playback.opened == opened) {
            playback.close()
            return
        }
        aside = 0f
        sunk = 0f
        leaving = false
    }

    fun lift(by: Float) {
        if (leaving) return
        down += by
        if (tall > 0f) sunk = (down / tall).coerceIn(0f, 1f)
    }

    fun lifted(velocity: Float) {
        val way = SwipeRules.turn(down, velocity, lift, flick)
        down = 0f
        if (leaving) return
        if (way != 0) feel(MobileHaptics.PRESS)
        if (way > 0) {
            close()
            return
        }
        job = scope.launch { sink(0f, MOVE_MS) }
        if (way < 0) playback.restore()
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
internal fun Modifier.stripTouch(motion: StripMotion): Modifier = onSizeChanged { motion.measured(it) }
    .draggable(
        rememberDraggableState(motion::drag), Orientation.Horizontal, onDragStarted = { motion.grab() }, onDragStopped = { motion.letGo(it) },
    )
    .draggable(
        rememberDraggableState(motion::lift), Orientation.Vertical, onDragStarted = { motion.grab() }, onDragStopped = { motion.lifted(it) },
    )

/** Moves the strip as a layer. The room it takes stays until it is gone, so the list over it is not laid out anew. */
internal fun Modifier.goesWith(motion: StripMotion): Modifier = graphicsLayer {
    translationX = motion.offset.x
    translationY = motion.offset.y
    alpha = motion.alpha
}
