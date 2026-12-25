package tv.own.owntv.features.mobile.kit

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/** A page over another one: touches that nothing on it took do not fall through to what is behind. */
internal fun Modifier.swallowTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent().changes.forEach { it.consume() }
    }
}
