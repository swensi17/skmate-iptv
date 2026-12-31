package tv.own.owntv.ui.stage

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import tv.own.owntv.ui.theme.MotionPrefs

/** A row of cards that goes along by short steps, see [goesByStep]. */
@Suppress("FunctionNaming")
@Composable
internal fun StepRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: LazyListScope.() -> Unit,
) = LazyRow(
    modifier.goesByStep(state, isRow = true), state, contentPadding,
    horizontalArrangement = horizontalArrangement, content = content,
)

/**
 * How a list follows the cursor: where to is the rule of the list ([LocalBringIntoViewSpec]), and the way there is a
 * short glide of what is already laid out. A press on the way sends it on from where it is, at the speed it has; under
 * a held key and where nothing moves it is there at once. The lazy lists of Compose take the place from the rule but
 * not the motion: theirs is three times as long, and goes on under a held key. It must be the last of the modifiers of
 * the list, which is then as large as the window of the list.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.goesByStep(state: ScrollableState, isRow: Boolean = false): Modifier {
    val rule = LocalBringIntoViewSpec.current
    val scope = rememberCoroutineScope()
    val isBack = isRow && LocalLayoutDirection.current == LayoutDirection.Rtl
    val steps = remember(state, rule, scope, isRow, isBack) {
        val steps = StepScroll(state, rule, scope, isRow, isBack)
        Modifier.onPlaced { steps.window = it }.onFocusedBoundsChanged(steps::onCursor)
    }
    return then(steps)
}

@OptIn(ExperimentalFoundationApi::class)
private class StepScroll(
    private val state: ScrollableState,
    private val rule: BringIntoViewSpec,
    private val scope: CoroutineScope,
    private val isRow: Boolean,
    /** From right to left: on is back for the list. */
    private val isBack: Boolean,
) {
    var window: LayoutCoordinates? = null
    private var card: LayoutCoordinates? = null
    private var isGoing = false
    private var speed = 0f

    /** Told of every move of the card too, as the list itself scrolls: only a new one is a step. */
    fun onCursor(now: LayoutCoordinates?) {
        if (now === card) return
        card = now
        if (now == null) return
        // Asked before the list stops it. A step that a finger or the page itself cut short leaves no speed behind.
        val isOnTheWay = isGoing
        if (!isOnTheWay) speed = 0f
        scope.launch {
            // The list asks for its own long scroll in this same moment, one after another for a row in a list. The
            // last to ask is the one that scrolls, and nothing has moved yet.
            repeat(BEHIND) { yield() }
            // A step under way to another card is over even when this one stands well.
            if (left(now) != 0f || isOnTheWay) state.scroll { go(now) }
        }
    }

    private suspend fun ScrollScope.go(card: LayoutCoordinates) {
        isGoing = true
        try {
            if (MotionPrefs.layerMs(STEP_MS) > 0) glide(left(card)) else speed = 0f
            // At once, or what is left when a row on the way turned out of another height.
            on(left(card))
        } finally {
            isGoing = false
        }
    }

    private suspend fun ScrollScope.glide(way: Float) {
        var gone = 0f
        AnimationState(0f, speed).animateTo(way, spring(stiffness = STEP_STIFF, visibilityThreshold = NEAR)) {
            val by = value - gone
            gone = value
            speed = velocity
            // The end of the list: there is no way on.
            if (abs(on(by)) < abs(by) - NEAR) cancelAnimation()
        }
        speed = 0f
    }

    private fun ScrollScope.on(by: Float): Float = if (isBack) -scrollBy(-by) else scrollBy(by)

    /** How far [card] is from its place now. */
    private fun left(card: LayoutCoordinates): Float {
        val window = window?.takeIf { it.isAttached && card.isAttached } ?: return 0f
        val at = window.localBoundingBoxOf(card, clipBounds = false)
        return if (isRow) {
            rule.calculateScrollDistance(at.left, at.width, window.size.width.toFloat())
        } else {
            rule.calculateScrollDistance(at.top, at.height, window.size.height.toFloat())
        }
    }
}

/** The usual time of a step: nine tenths of the way in 60 ms, all but a hundredth in 105. */
internal const val STEP_MS = 120
private const val STEP_STIFF = 4_000f
private const val NEAR = 0.5f

/** More than there are lists one in another, twice. */
private const val BEHIND = 8
