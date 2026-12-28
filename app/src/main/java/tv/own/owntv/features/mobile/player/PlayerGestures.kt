@file:Suppress("MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.mobile.player

import kotlin.math.abs
import kotlin.math.roundToInt

/** What a finger moving over the picture does. */
internal enum class PlayerDrag { BRIGHTNESS, VOLUME, SEEK, CHANNEL, SIDEWAYS, MINIMISE, EXPAND }

/** The third of the picture a tap lands on, with what the viewer can tell it to do. */
internal enum class PlayerTap(val once: PlayerGesture, val twice: PlayerGesture) {
    LEFT(PlayerGesture.TAP_LEFT, PlayerGesture.DOUBLE_LEFT),
    CENTER(PlayerGesture.TAP_CENTER, PlayerGesture.DOUBLE_CENTER),
    RIGHT(PlayerGesture.TAP_RIGHT, PlayerGesture.DOUBLE_RIGHT),
}

/**
 * The decisions behind the touches on the picture, kept apart from the drawing so they can be tested.
 * Left and right are the glass itself and never mirrored: in every language brightness is under the left
 * thumb and forward is to the right, as in every player on a phone.
 */
internal object PlayerGestures {
    /** The outer part of each side that sets brightness (left) or volume (right). */
    private const val EDGE_SHARE = 0.3f

    /** Along the top and bottom edges a swipe belongs to the system (notifications, home). */
    private const val SYSTEM_EDGE_SHARE = 0.08f

    /** Along the sides it is the system's Back. */
    private const val BACK_EDGE_SHARE = 0.04f

    /** A full sweep of the picture's height goes through the whole range. */
    private const val LEVEL_PER_HEIGHT = 1.15f

    /** A full sweep of the width winds this far, or a third of a short film. */
    private const val SEEK_PER_WIDTH_MS = 180_000f
    private const val SHORT_SHARE = 0.33f

    /** This much of the height switches the channel. */
    private const val CHANNEL_SHARE = 0.16f

    /** And this much of the width. */
    private const val SIDEWAYS_SHARE = 0.15f

    /** This much of the height puts the player away, or opens it on the whole screen. */
    private const val PULL_SHARE = 0.25f

    private const val ZOOM_IN_FROM = 1.12f
    private const val ZOOM_OUT_FROM = 0.89f
    private const val QUARTER_TURN = 90
    private const val TILT = 20
    private const val HALF_TURN = 180
    private const val THIRD = 1f / 3f

    /**
     * Which gesture starts at ([x], [y]) moving by ([dx], [dy]); null when it belongs to the system or
     * to nothing. A film and the archive are always wound sideways, a channel [onAir] does what [told] says.
     */
    @Suppress("LongParameterList", "CyclomaticComplexMethod")
    fun dragFor(x: Float, y: Float, dx: Float, dy: Float, width: Float, height: Float, full: Boolean, canZap: Boolean, onAir: Boolean, told: (PlayerGesture) -> PlayerAction = { it.usual }): PlayerDrag? {
        if (width <= 0f || height <= 0f) return null
        val edge = if (full) height * SYSTEM_EDGE_SHARE else 0f
        val vertical = abs(dy) > abs(dx)
        return when {
            vertical && (y < edge || y > height - edge) -> null
            !vertical && (x < width * BACK_EDGE_SHARE || x > width * (1f - BACK_EDGE_SHARE)) -> null
            !vertical -> if (onAir) sideways(told(if (dx < 0f) PlayerGesture.SWIPE_LEFT else PlayerGesture.SWIPE_RIGHT)) else PlayerDrag.SEEK
            // Over the small picture of an upright phone down puts the player away and up opens it wide.
            !full -> if (dy > 0f) PlayerDrag.MINIMISE else PlayerDrag.EXPAND
            x < width * EDGE_SHARE -> upDown(told(PlayerGesture.UP_DOWN_LEFT), canZap)
            x > width * (1f - EDGE_SHARE) -> upDown(told(PlayerGesture.UP_DOWN_RIGHT), canZap)
            // A film has no channels to switch: there the middle puts it away.
            !canZap && told(PlayerGesture.UP_DOWN_CENTER) == PlayerAction.SWITCH -> if (dy > 0f) PlayerDrag.MINIMISE else null
            else -> upDown(told(PlayerGesture.UP_DOWN_CENTER), canZap)
        }
    }

    private fun sideways(action: PlayerAction): PlayerDrag? = when (action) {
        PlayerAction.NOTHING -> null
        PlayerAction.WIND -> PlayerDrag.SEEK
        else -> PlayerDrag.SIDEWAYS
    }

    private fun upDown(action: PlayerAction, canZap: Boolean): PlayerDrag? = when (action) {
        PlayerAction.BRIGHTNESS -> PlayerDrag.BRIGHTNESS
        PlayerAction.VOLUME -> PlayerDrag.VOLUME
        PlayerAction.SWITCH -> if (canZap) PlayerDrag.CHANNEL else null
        else -> null
    }

    /** A level (0..1) after the finger moved [dy] pixels; up is more, [speed] times as much. */
    fun level(start: Float, dy: Float, height: Float, speed: Float = 1f): Float =
        if (height <= 0f) start else (start - dy / height * LEVEL_PER_HEIGHT * speed).coerceIn(0f, 1f)

    /** How far a sideways move of [dx] winds a film of [durationMs] (0 when unknown). */
    fun seekMs(dx: Float, width: Float, durationMs: Long): Long {
        if (width <= 0f) return 0L
        val range = if (durationMs > 0) minOf(SEEK_PER_WIDTH_MS, durationMs * SHORT_SHARE) else SEEK_PER_WIDTH_MS
        return (dx / width * range).toLong()
    }

    /** The place a wind ends at, inside the film. */
    fun seekTarget(positionMs: Long, deltaMs: Long, durationMs: Long): Long {
        val end = if (durationMs > 0) durationMs else Long.MAX_VALUE
        return (positionMs + deltaMs).coerceIn(0L, end)
    }

    /** Pulled far enough down to put the player away. */
    fun minimises(dy: Float, height: Float): Boolean = height > 0f && dy > height * PULL_SHARE

    /** Pulled far enough up to open on the whole screen. */
    fun expands(dy: Float, height: Float): Boolean = minimises(-dy, height)

    /** Swiped up: the next channel (1); down: the one before (-1); too short: 0. */
    fun channelStep(dy: Float, height: Float): Int = step(dy, height * CHANNEL_SHARE)

    /** Swiped far enough to a side, or null. */
    fun swiped(dx: Float, width: Float): PlayerGesture? = when (step(dx, width * SIDEWAYS_SHARE)) {
        1 -> PlayerGesture.SWIPE_LEFT
        -1 -> PlayerGesture.SWIPE_RIGHT
        else -> null
    }

    private fun step(moved: Float, enough: Float): Int = when {
        enough <= 0f || abs(moved) < enough -> 0
        moved < 0 -> 1
        else -> -1
    }

    fun third(x: Float, width: Float): PlayerTap = when {
        x < width * THIRD -> PlayerTap.LEFT
        x > width * (1f - THIRD) -> PlayerTap.RIGHT
        else -> PlayerTap.CENTER
    }

    /** Fingers spread: fill the screen (true); pinched: the whole picture (false); a tremble: null. */
    fun pinchFills(scale: Float): Boolean? = when {
        scale >= ZOOM_IN_FROM -> true
        scale <= ZOOM_OUT_FROM -> false
        else -> null
    }

    /** [degrees] from upright, as the sensor tells it; lying flat it tells -1. */
    fun heldSideways(degrees: Int): Boolean = degrees >= 0 && abs(degrees % HALF_TURN - QUARTER_TURN) <= TILT

    /** A 0..1 level on the device's own scale of volume steps. */
    fun volumeStep(level: Float, max: Int): Int = (level * max).roundToInt().coerceIn(0, max)
}
