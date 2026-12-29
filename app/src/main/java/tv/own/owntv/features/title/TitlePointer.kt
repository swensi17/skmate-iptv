package tv.own.owntv.features.title

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import tv.own.owntv.features.live.edgeScrollSpec

/** Whether the viewer points, with a mouse, an air remote or a finger; any key ends it. */
internal class Pointer {
    var isOn = false
}

internal fun Modifier.pointed(pointer: Pointer): Modifier = onPreviewKeyEvent {
    pointer.isOn = false
    false
}.pointerInput(pointer) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            pointer.isOn = true
        }
    }
}

/**
 * The press of a mouse gives what it is on the focus. The page must not scroll to it then: it would slide away from
 * under the pointer, and the press would be lost or open something else.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class StillUnderPointer(private val pointer: Pointer) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (pointer.isOn) 0f else edgeScrollSpec.calculateScrollDistance(offset, size, containerSize)
}
