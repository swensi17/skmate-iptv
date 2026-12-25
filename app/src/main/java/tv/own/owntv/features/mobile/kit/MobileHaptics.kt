@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView

/** What the hand is told: a choice, a button, a switch turned, something done, something that failed. */
internal enum class MobileTouch { TICK, PRESS, ON, OFF, DONE, FAIL }

/**
 * The system's own effect for [touch] on Android [sdk]: each maker tunes them to the motor of its phone, and the
 * phone's setting for touch vibration applies. Older versions get the nearest one they know.
 */
@SuppressLint("InlinedApi")
internal fun hapticFor(touch: MobileTouch, sdk: Int): Int = when (touch) {
    MobileTouch.TICK -> if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
    MobileTouch.PRESS -> HapticFeedbackConstants.CONTEXT_CLICK
    MobileTouch.ON -> if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CONTEXT_CLICK
    MobileTouch.OFF -> if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
    MobileTouch.DONE -> if (sdk >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
    MobileTouch.FAIL -> if (sdk >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
}

@Composable
internal fun rememberTouch(): (MobileTouch) -> Unit {
    val view = LocalView.current
    return remember(view) { { touch -> view.performHapticFeedback(hapticFor(touch, Build.VERSION.SDK_INT)) } }
}

/** [action] that is also felt. */
@Composable
internal fun felt(touch: MobileTouch = MobileTouch.TICK, action: () -> Unit): () -> Unit {
    val feel = rememberTouch()
    val act = rememberUpdatedState(action)
    return remember(feel, touch) {
        {
            feel(touch)
            act.value()
        }
    }
}

/** Felt once, when what it stands in appears. */
@Composable
internal fun FeelOnce(touch: MobileTouch) {
    val feel = rememberTouch()
    LaunchedEffect(Unit) { feel(touch) }
}
