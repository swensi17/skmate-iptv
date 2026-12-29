package tv.own.owntv.features.epg

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/** How long after the start of the hours the moment [x] px along them is. */
internal fun guideTime(x: Float, pxPerMin: Float): Long = (x / pxPerMin * MS_PER_MIN).toLong()

/**
 * A mouse, an air remote or a finger on a row of the guide: a press picks the programme under it, as OK on it does, a
 * held one opens its menu, and letting go then does nothing more.
 */
@Composable
internal fun Modifier.guidePointer(timeAt: (Float) -> Long, onPick: (Long) -> Unit, onHold: (Long) -> Unit): Modifier {
    val time by rememberUpdatedState(timeAt)
    val pick by rememberUpdatedState(onPick)
    val hold by rememberUpdatedState(onHold)
    return pointerInput(Unit) {
        detectTapGestures(onLongPress = { hold(time(it.x)) }, onTap = { pick(time(it.x)) })
    }
}

private const val MS_PER_MIN = 60_000f
