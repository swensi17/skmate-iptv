@file:Suppress("MaxLineLength", "MatchingDeclarationName")

package tv.own.owntv.features.mobile.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.own.owntv.features.mobile.StripMotion
import tv.own.owntv.ui.theme.MotionPrefs

internal const val FILM_RATIO = 16f / 9f

/** How wide a film stands in a box of [width] by [height]. */
internal fun filmSpan(width: Float, height: Float): Float = minOf(width, height * FILM_RATIO)

/**
 * Where the picture is drawn, in window pixels: its middle and how wide a film on it is. [open] is 1 for a player
 * over the app and 0 for one put away, [corner] how round it is there.
 */
internal data class Spot(val x: Float, val y: Float, val span: Float, val open: Float, val corner: Float = 0f) {
    fun towards(to: Spot, share: Float): Spot = Spot(
        x + (to.x - x) * share, y + (to.y - y) * share, span + (to.span - span) * share, open + (to.open - open) * share,
        corner + (to.corner - corner) * share,
    )

    companion object {
        fun of(place: Rect, open: Float, corner: Float = 0f) = Spot(place.center.x, place.center.y, filmSpan(place.width, place.height), open, corner)
    }
}

private const val MOVE_MS = 220
private const val BACK_MS = 160

/** The picture follows the finger over at least this much of the window before it is all the way down. */
private const val SHORTEST_PULL = 0.4f

/**
 * The picture on its way between the strip, the page and the whole screen. The video's view keeps one size through
 * all of it and only its layer is moved and scaled: a surface given a new size on every frame blinks and lags behind.
 */
@Stable
internal class PlayerMotion(private val scope: CoroutineScope, private val strip: () -> StripMotion? = { null }) {
    /** Where it stands or goes to. */
    var layout by mutableStateOf<PlayerLayout?>(null)
        private set
    var moving by mutableStateOf(false)
        private set
    private var window = Size.Zero
    private var from by mutableStateOf<Spot?>(null)
    private var to by mutableStateOf<Spot?>(null)

    /** Where a pull down leads. */
    private var rest by mutableStateOf<Spot?>(null)
    private var way by mutableFloatStateOf(1f)
    private var flight: Job? = null
    private var back: Job? = null

    /** Nothing played while the page was already there: what comes next is opened by hand, and slides in. */
    private var wasIdle = false

    /** How far down a finger holds the player, in pixels. */
    var pull by mutableFloatStateOf(0f)

    fun idle() {
        flight?.cancel()
        back?.cancel()
        layout = null
        moving = false
        from = null
        to = null
        pull = 0f
        wasIdle = true
    }

    fun spot(): Spot? {
        val put = to ?: return null
        val end = if (layout == PlayerLayout.MINI) strip()?.carries(put) ?: put else put
        val base = from?.towards(end, way) ?: end
        val low = rest.takeIf { pull > 0f }
        return low?.let { base.towards(it, (pull / maxOf(it.y - base.y, window.height * SHORTEST_PULL)).coerceIn(0f, 1f)) } ?: base
    }

    /** The player takes the whole window and stands still. */
    val isWhole: Boolean get() = layout?.small == false && (spot()?.open ?: 0f) >= 1f

    /** The player stands as [stage] says now. In the same layout and window the picture just stays with its place. */
    fun stand(stage: PlayerStage) {
        val layout = stage.layout
        val window = stage.window
        val to = stage.target
        val rest = stage.rest
        if (layout == this.layout && window == this.window) {
            this.to = to
            this.rest = rest
            return
        }
        // A window that was turned or resized is drawn anew by the system: there is nothing to slide from.
        val same = this.window == window || this.layout == null
        val start = spot() ?: to.takeIf { wasIdle && it.open > 0f }?.let { it.copy(y = window.height + it.span / 2, open = 0f) }
        this.layout = layout
        this.window = window
        this.to = to
        this.rest = rest
        flight?.cancel()
        back?.cancel()
        pull = 0f
        val ms = MotionPrefs.partMs(MotionPrefs.Part.PLAYER, MOVE_MS)
        if (!same || start == null || ms == 0) {
            from = null
            way = 1f
            moving = false
            return
        }
        from = start
        way = 0f
        moving = true
        flight = scope.launch {
            animate(0f, 1f, animationSpec = tween(ms, easing = FastOutSlowInEasing)) { v, _ -> way = v }
            from = null
            moving = false
        }
    }

    /** Let go too early: back up. */
    fun release() {
        val ms = MotionPrefs.partMs(MotionPrefs.Part.PLAYER, BACK_MS)
        if (ms == 0) pull = 0f
        if (pull > 0f) back = scope.launch { animate(pull, 0f, animationSpec = tween(ms)) { v, _ -> pull = v } }
    }

    /** A finger takes the player, also on its way back up. */
    fun grab() {
        back?.cancel()
    }
}

/** Draws a box laid out at [place] where [motion] has the picture. The buttons [isOver] it are there while it stands. */
internal fun Modifier.movesWith(motion: PlayerMotion, place: Rect, isOver: Boolean = false): Modifier = graphicsLayer {
    val spot = motion.spot() ?: return@graphicsLayer
    val scale = spot.span / filmSpan(place.width, place.height).coerceAtLeast(1f)
    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = scale
    scaleY = scale
    translationX = spot.x - scale * place.width / 2 - place.left
    translationY = spot.y - scale * place.height / 2 - place.top
    if (isOver && spot.open < 1f) alpha = 0f
}

/** What is around the picture: never above its lower edge, and down with the [ground] when the player goes. */
internal fun Modifier.goesUnder(motion: PlayerMotion, place: Rect): Modifier = graphicsLayer {
    val spot = motion.spot() ?: return@graphicsLayer
    val height = place.height * spot.span / filmSpan(place.width, place.height).coerceAtLeast(1f)
    translationY = maxOf(spot.y + height / 2 - place.bottom, (1f - spot.open) * size.height)
}

/** What the player stands on goes down as one plate: a window that is seen through would be drawn twice. */
internal fun Modifier.ground(motion: PlayerMotion): Modifier = graphicsLayer { translationY = (1f - (motion.spot()?.open ?: 1f)) * size.height }

/**
 * Round corners for a picture in the strip, painted over it in the strip's own [color]: a video surface lies behind
 * the window and is not cut by a clip. They come only at the very end of the way, over the strip.
 */
internal fun Modifier.cornersOver(motion: PlayerMotion, color: Color): Modifier = drawWithContent {
    drawContent()
    val spot = motion.spot() ?: return@drawWithContent
    val shut = 1f - spot.open
    val radius = spot.corner * shut * shut * shut
    if (radius <= 0f) return@drawWithContent
    val own = radius * filmSpan(size.width, size.height) / spot.span.coerceAtLeast(1f)
    // A hair over the edge, or the video would show through as a thin line.
    val box = Rect(0f, 0f, size.width, size.height)
    val path = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(box.inflate(1f))
        addRoundRect(RoundRect(box, CornerRadius(own)))
    }
    drawPath(path, color)
}
