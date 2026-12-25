package tv.own.owntv.features.mobile.kit

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * A page over another one: touches that nothing on it took do not fall through to what is behind. Being hit is
 * enough for that. Consuming the moves here would also stop the page's own list from scrolling: a drag that has
 * not yet gone far enough gives up as soon as anyone else takes the finger.
 */
internal fun Modifier.swallowTouches(): Modifier = pointerInput(Unit) {}
