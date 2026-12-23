package tv.own.owntv.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.format.localizedDecimal
import tv.own.owntv.ui.theme.hudAccent
import tv.own.owntv.ui.theme.hudOnAccent

/** "1:02:03" or "2:03" in the viewer's own digits. */
@Composable
internal fun formatTime(ms: Long): String = tv.own.owntv.ui.components.formatTimestamp(ms)

/** Focus on the player's chrome: the accent that reads over video, ringed in [ring]. */
@Composable
internal fun hudFocus(ring: Color) = tv.own.owntv.ui.theme.StageAccent(hudAccent, hudOnAccent, ring)

@Composable
internal fun formatSpeed(speed: Double): String = if (speed == 1.0) {
    stringResource(R.string.player_speed_normal_short)
} else {
    stringResource(R.string.player_speed, localizedDecimal(speed))
}

/**
 * A pointer (an air mouse, a gyro remote, a mouse) on a bar: a click lands on that point, a drag lands where it
 * lets go. [onFraction] gets the share of the bar's width, 0 at the left end. Remote keys are untouched.
 */
@Composable
internal fun Modifier.pointerSeek(onFraction: (Float) -> Unit): Modifier {
    // The gestures outlive a composition; what they call has to know where playback is now, not at the first click.
    val seek by rememberUpdatedState(onFraction)
    return this
        .pointerInput(Unit) {
            detectTapGestures { o -> seek((o.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) }
        }
        .pointerInput(Unit) {
            var x = 0f
            detectHorizontalDragGestures(
                onDragStart = { o -> x = o.x },
                onDragEnd = { seek((x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) },
            ) { change, dx -> change.consume(); x += dx }
        }
}

/** A pointer's click on a key or a tile that the remote presses with OK. */
@Composable
internal fun Modifier.pointerPress(onPress: () -> Unit): Modifier {
    val press by rememberUpdatedState(onPress)
    return pointerInput(Unit) { detectTapGestures { press() } }
}

/** One press of rewind or forward on a live channel's archive, when a remote button is set to it. */
internal const val LIVE_SCRUB_STEP_SEC = 60
