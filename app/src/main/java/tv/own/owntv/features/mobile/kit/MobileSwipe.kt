@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

/** What a swipe comes to, kept apart from the drawing so it can be tested. */
internal object SwipeRules {
    /** Where there is nothing to turn to, the page gives only this much. */
    private const val LOOSE = 0.12f

    /** A flick is enough from this part of the way. */
    private const val FLICK_SHARE = 0.2f

    fun follow(moved: Float, open: Boolean): Float = if (open) moved else moved * LOOSE

    /** Let go [moved] away at [velocity]: 1 or -1, the way it turns, or 0 when it goes back. A flick back always does. */
    fun turn(moved: Float, velocity: Float, reach: Float, flick: Float): Int {
        val flicked = abs(velocity) >= flick
        val along = velocity * moved > 0f
        val turns = when {
            reach <= 0f || moved == 0f || (flicked && !along) -> false
            abs(moved) >= reach -> true
            else -> flicked && abs(moved) >= reach * FLICK_SHARE
        }
        return if (turns) moved.sign.toInt() else 0
    }
}

/**
 * How far the finger went between its last move and letting go. While a page is drawn for the first time the moves
 * pile up, and the rest of the way comes with the finger already off the glass: a drag leaves that out.
 */
private class LastStretch {
    var by = 0f
}

private fun Modifier.notes(stretch: LastStretch): Modifier = pointerInput(stretch) {
    awaitPointerEventScope {
        while (true) {
            val off = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToUpIgnoreConsumed() }
            stretch.by = off?.let { it.position.x - it.previousPosition.x } ?: 0f
        }
    }
}

/** What lies beside a page: its name and the way there. */
internal class Neighbour(val name: String, val go: () -> Unit)

/** What lies beyond the first and the last page of a strip of pages: the sections next to this one. */
internal class SwipeEdges(val before: Neighbour? = null, val after: Neighbour? = null)

internal val LocalSwipeEdges = compositionLocalOf { SwipeEdges() }

private val PeekWidth = 104.dp
private val Flick = 450.dp
private const val REACH_SHARE = 0.28f
private const val ENTER_SHARE = 0.25f
private const val OUT_MS = 140
private const val IN_MS = 150

/** Whether a page opened by a button comes in from the side, or stands in its place at once. */
private val isSlidIn: Boolean get() = MotionPrefs.partMs(MotionPrefs.Part.PAGES, IN_MS) > 0

/** Away from its place, [moved] pixels towards the end of the line; before it is what lies at the start. */
@Stable
private class PagesMotion(private val scope: CoroutineScope, private val feel: (MobileHaptics) -> Unit, private val peek: Float, private val flick: Float, enter: Int) {
    var moved by mutableFloatStateOf(0f)
        private set

    /** How much of the way in is still left, from the side [side]. */
    private var entering by mutableFloatStateOf(if (enter != 0 && isSlidIn) 1f else 0f)
    private var side = enter
    var turning by mutableStateOf(false)
        private set
    var armed by mutableStateOf(false)
        private set
    private var width = 0f
    private var raw = 0f
    private var job: Job? = null
    val reach: Float get() = minOf(width * REACH_SHARE, peek)

    fun measured(px: Int) {
        width = px.toFloat()
    }

    /** Where the page stands, with the way in counted. */
    fun place(size: Float): Float = moved + side * entering * size * ENTER_SHARE

    fun grab() {
        job?.cancel()
        entering = 0f
        raw = moved
    }

    fun drag(by: Float, before: Boolean, after: Boolean) {
        raw += by
        val open = if (raw > 0f) before else after
        moved = SwipeRules.follow(raw, open)
        val there = open && abs(raw) >= reach
        if (there && !armed) feel(MobileHaptics.PRESS)
        armed = there
    }

    fun letGo(velocity: Float, before: Neighbour?, after: Neighbour?) {
        val way = SwipeRules.turn(raw, velocity, reach, flick)
        val next = if (way > 0) before else after
        armed = false
        job = scope.launch { if (way == 0 || next == null) back() else turn(way, next) }
    }

    private suspend fun back() = animate(moved, 0f, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, IN_MS), easing = LinearOutSlowInEasing)) { v, _ -> moved = v }

    private suspend fun turn(way: Int, next: Neighbour) {
        turning = true
        try {
            animate(moved, way * width, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, OUT_MS), easing = FastOutLinearInEasing)) { v, _ -> moved = v }
            next.go()
            side = -way
            entering = 1f
        } finally {
            moved = 0f
            turning = false
        }
        come()
    }

    /** A finger stops it as any other motion. */
    fun enter() {
        job = scope.launch { come() }
    }

    private suspend fun come() {
        if (entering > 0f) animate(entering, 0f, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, IN_MS), easing = LinearOutSlowInEasing)) { v, _ -> entering = v }
    }
}

/**
 * A page that turns to the one beside it under a finger. The name of what comes slides in with the edge and lights
 * up where letting go turns. [enter] is the side the page itself comes from when it is new: 1 the end, -1 the start.
 */
@Composable
internal fun SwipePages(before: Neighbour?, after: Neighbour?, modifier: Modifier = Modifier, enter: Int = 0, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val feel = rememberTouch()
    val density = LocalDensity.current
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val motion = remember(density, feel) { with(density) { PagesMotion(scope, feel, PeekWidth.toPx(), Flick.toPx(), enter) } }
    val start by rememberUpdatedState(before)
    val end by rememberUpdatedState(after)
    val stretch = remember { LastStretch() }
    LaunchedEffect(motion) { motion.enter() }
    Box(
        modifier.fillMaxSize().clipToBounds().onSizeChanged { motion.measured(it.width) }.notes(stretch).draggable(
            rememberDraggableState { motion.drag(it * dir, start != null, end != null) },
            Orientation.Horizontal,
            enabled = !motion.turning,
            onDragStarted = { motion.grab() },
            onDragStopped = { velocity ->
                motion.drag(stretch.by * dir, start != null, end != null)
                motion.letGo(velocity * dir, start, end)
            },
        ),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = dir * motion.place(size.width) }) { content() }
        val aside by remember(motion) { derivedStateOf { motion.moved.sign.toInt() } }
        (if (aside > 0) before else after)?.takeIf { aside != 0 }?.let { Peek(it.name, motion, aside, dir) }
    }
}

/** The name of the page beside this one, tied to its edge. */
@Composable
private fun BoxScope.Peek(name: String, motion: PagesMotion, side: Int, dir: Float) {
    Text(
        name, style = MobileType.Button, color = if (motion.armed || motion.turning) StageColors.Text else StageColors.Muted,
        textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(if (side > 0) Alignment.CenterStart else Alignment.CenterEnd).width(PeekWidth).graphicsLayer {
            translationX = dir * (motion.moved - side * size.width)
            alpha = (abs(motion.moved) / motion.reach.coerceAtLeast(1f)).coerceIn(0f, 1f)
        }.padding(horizontal = 8.dp).clearAndSetSemantics {},
    )
}

private const val AWAY_REACH = 0.3f
private const val AWAY_MS = 140

/** Something that slides away over the end edge: a page on top of another, a panel. [share] of it is gone. */
@Stable
internal class SlideMotion(private val scope: CoroutineScope, private val feel: (MobileHaptics) -> Unit, private val flick: Float, start: Float, private val onGone: () -> Unit) {
    var share by mutableFloatStateOf(start)
        private set
    private var width = 0f
    private var armed = false
    private var leaving = false
    private var job: Job? = null

    fun measured(px: Int) {
        width = px.toFloat()
    }

    fun grab() {
        if (!leaving) job?.cancel()
    }

    fun drag(by: Float) {
        if (leaving || width <= 0f) return
        share = (share + by / width).coerceIn(0f, 1f)
        val there = share >= AWAY_REACH
        if (there && !armed) feel(MobileHaptics.PRESS)
        armed = there
    }

    fun letGo(velocity: Float) {
        if (leaving) return
        if (SwipeRules.turn(share * width, velocity, width * AWAY_REACH, flick) > 0) leave() else come()
    }

    /** In its place, from wherever it is now. Back or a finger stops it on the way. */
    fun come() {
        val ms = MotionPrefs.partMs(MotionPrefs.Part.PAGES, IN_MS)
        job?.cancel()
        job = scope.launch { animate(share, 0f, animationSpec = tween(ms, easing = LinearOutSlowInEasing)) { v, _ -> share = v } }
    }

    fun leave() {
        if (leaving) return
        leaving = true
        job?.cancel()
        scope.launch {
            animate(share, 1f, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, AWAY_MS), easing = FastOutLinearInEasing)) { v, _ -> share = v }
            onGone()
            // A page with steps stays, on another one of them.
            share = 0f
            armed = false
            leaving = false
        }
    }
}

@Composable
internal fun rememberSlideMotion(enters: Boolean, onGone: () -> Unit): SlideMotion {
    val scope = rememberCoroutineScope()
    val feel = rememberTouch()
    val gone by rememberUpdatedState(onGone)
    val flick = with(LocalDensity.current) { Flick.toPx() }
    val motion = remember(feel, flick) { SlideMotion(scope, feel, flick, if (enters && isSlidIn) 1f else 0f) { gone() } }
    LaunchedEffect(motion) { if (motion.share > 0f) motion.come() }
    return motion
}

/** Takes the finger for [motion]. It stands around what moves, never on it: there the finger would move along. */
@Composable
internal fun Modifier.slidesAway(motion: SlideMotion, enabled: Boolean = true): Modifier {
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val stretch = remember { LastStretch() }
    return notes(stretch).draggable(
        rememberDraggableState { motion.drag(it * dir) }, Orientation.Horizontal, enabled,
        onDragStarted = { motion.grab() },
        onDragStopped = { velocity ->
            motion.drag(stretch.by * dir)
            motion.letGo(velocity * dir)
        },
    )
}

/** What [slidesAway] moves. */
@Composable
internal fun Modifier.slidWith(motion: SlideMotion): Modifier {
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    return onSizeChanged { motion.measured(it.width) }.graphicsLayer { translationX = dir * motion.share * size.width }
}

/**
 * How a page stands among the ones opened: [enters] when it was opened just now, [top] when nothing lies over it.
 * As a [tab] it is a section itself: there is nothing under it to go back to. [cover] is told when the page hides what
 * is under it, which is not before it [hasCome].
 */
internal class PagePlace(
    val enters: Boolean,
    val top: Boolean,
    val tab: Boolean = false,
    val cover: PageCover? = null,
    val hasCome: () -> Boolean = { true },
)

internal val LocalPagePlace = compositionLocalOf { PagePlace(enters = false, top = true) }

/** Along the edge of a page of which [share] is gone: the same colour as the one under it, it needs one. */
private fun DrawScope.sideLine(ink: Color, share: Float, isRtl: Boolean) {
    val thick = 1.dp.toPx()
    val at = share * size.width
    drawRect(ink, Offset(if (isRtl) size.width - at else at - thick, 0f), Size(thick, size.height))
}

/** A page over another: a swipe from anywhere on it takes it off, and what is under it shows as it goes. */
@Composable
internal fun SwipeBack(swipes: Boolean, slides: Boolean, onBack: () -> Unit, content: @Composable (back: () -> Unit) -> Unit) {
    val place = LocalPagePlace.current
    if (place.tab) {
        Box(Modifier.fillMaxSize()) { content(onBack) }
        return
    }
    val motion = rememberSlideMotion(place.enters, onBack)
    val back = if (slides) motion::leave else onBack
    BackHandler(enabled = slides && place.top, onBack = back)
    val cover = place.cover
    val hasCome by rememberUpdatedState(place.hasCome)
    DisposableEffect(cover, motion) {
        cover?.lies { motion.share == 0f && hasCome() }
        onDispose { cover?.gone() }
    }
    val ink = edgeInk
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        Modifier.fillMaxSize().drawBehind { if (motion.share > 0f) sideLine(ink, motion.share, isRtl) }.slidesAway(motion, swipes),
    ) {
        Box(Modifier.fillMaxSize().slidWith(motion)) { content(back) }
    }
}
