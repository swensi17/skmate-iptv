@file:Suppress("MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import kotlinx.coroutines.withTimeoutOrNull

/** What the picture does with the touches [playerTouch] made out. */
internal interface PlayerTouchTarget {
    val full: Boolean
    val canZap: Boolean

    /** A channel as it goes out, not its archive. */
    val onAir: Boolean

    /** What the viewer told [gesture] to do. */
    fun told(gesture: PlayerGesture): PlayerAction

    fun tap(where: PlayerTap)
    fun doubleTap(where: PlayerTap)
    fun dragStart(drag: PlayerDrag)

    /** [moved] is the whole way from where the finger landed. */
    fun drag(drag: PlayerDrag, moved: Offset, width: Float, height: Float)
    fun dragEnd(drag: PlayerDrag, moved: Offset, width: Float, height: Float)
    fun pinch(fills: Boolean)
}

/**
 * One finger: a tap, a double tap or a drag; two: a pinch. Decided once per touch and kept until it lifts. A drag
 * may begin on a button too, they take up half of the small picture; a tap there stays the button's.
 */
internal fun Modifier.playerTouch(target: () -> PlayerTouchTarget): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        when (val move = awaitMove(down, target())) {
            Move.Tap -> awaitSecondTap(PlayerGestures.third(down.position.x, size.width.toFloat()), target())
            Move.None -> Unit
            is Move.Pinch -> followPinch(move.scale, target())
            is Move.Drag -> followDrag(down, move, target())
        }
    }
}

private sealed interface Move {
    data object Tap : Move
    data object None : Move
    data class Pinch(val scale: Float) : Move
    data class Drag(val drag: PlayerDrag, val from: Offset) : Move
}

private fun PointerEvent.twoFingers() = changes.count { it.pressed } > 1

private suspend fun AwaitPointerEventScope.awaitMove(down: PointerInputChange, target: PlayerTouchTarget): Move {
    val onButton = down.isConsumed
    var found: Move? = null
    while (found == null) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id }
        val moved = (change?.position ?: down.position) - down.position
        found = when {
            event.twoFingers() -> Move.Pinch(event.calculateZoom())
            change == null -> Move.None
            !change.pressed -> if (onButton || change.isConsumed) Move.None else Move.Tap
            // The time line follows the finger itself.
            change.isConsumed -> Move.None
            moved.getDistance() > viewConfiguration.touchSlop -> {
                val drag = PlayerGestures.dragFor(
                    down.position.x, down.position.y, moved.x, moved.y,
                    size.width.toFloat(), size.height.toFloat(), target.full, target.canZap, target.onAir, target::told,
                )
                if (drag == null) {
                    Move.None
                } else {
                    change.consume()
                    Move.Drag(drag, change.position)
                }
            }
            else -> null
        }
    }
    return found
}

/** A tap counts only once a second one did not follow, or a double tap would flash the buttons; where that does nothing, at once. */
private suspend fun AwaitPointerEventScope.awaitSecondTap(where: PlayerTap, target: PlayerTouchTarget) {
    if (target.told(where.twice) == PlayerAction.NOTHING) {
        target.tap(where)
        return
    }
    val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() }
    if (second == null) {
        target.tap(where)
    } else {
        second.consume()
        target.doubleTap(PlayerGestures.third(second.position.x, size.width.toFloat()))
        awaitLift()
    }
}

private suspend fun AwaitPointerEventScope.awaitLift() {
    do {
        val event = awaitPointerEvent()
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}

private suspend fun AwaitPointerEventScope.followPinch(start: Float, target: PlayerTouchTarget) {
    var scale = start
    do {
        val event = awaitPointerEvent()
        if (event.twoFingers()) scale *= event.calculateZoom()
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
    PlayerGestures.pinchFills(scale)?.let(target::pinch)
}

private suspend fun AwaitPointerEventScope.followDrag(down: PointerInputChange, move: Move.Drag, target: PlayerTouchTarget) {
    val width = size.width.toFloat()
    val height = size.height.toFloat()
    var moved = Offset.Zero
    target.dragStart(move.drag)
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id && it.pressed } ?: break
        if (change.positionChanged()) {
            moved = change.position - move.from
            target.drag(move.drag, moved, width, height)
            change.consume()
        }
    }
    target.dragEnd(move.drag, moved, width, height)
}
