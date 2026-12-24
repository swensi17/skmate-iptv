package tv.own.owntv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay

/** Settings › Player: the spinner shows as soon as a channel starts to open. Off, only once it takes long. */
val LocalChannelSpinner = compositionLocalOf { true }

/**
 * The spinner over a channel that is opening. With the setting off a quick switch goes without it, and it still comes
 * up after [SPINNER_LATE_MS] or while the provider makes us wait ([waiting]): a slow channel must not look frozen.
 */
@Suppress("FunctionNaming")
@Composable
fun ChannelSpinner(
    /** The channel being opened: another one starts the wait again. */
    channel: Any?,
    sizeDp: Int,
    color: Color = Color.White.copy(alpha = 0.9f),
    waiting: Boolean = false,
) {
    val late by produceState(false, channel) {
        value = false
        delay(SPINNER_LATE_MS)
        value = true
    }
    if (LocalChannelSpinner.current || late || waiting) OwnTVSpinner(sizeDp = sizeDp, color = color)
}

private const val SPINNER_LATE_MS = 5_000L
