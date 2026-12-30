@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/** What the hand is told: a choice, a button, a switch turned, something done, something that failed. */
internal enum class MobileHaptics { TICK, PRESS, ON, OFF, DONE, FAIL }

/** How strong the phone answers a touch. The names are stored: add, never rename. */
internal enum class TouchForce { OFF, LIGHT, MEDIUM, STRONG }

/** Silent and buzzing stretches in turn, in milliseconds, and how hard each one is, 0..255. */
internal class Pulse(val timings: LongArray, val amplitudes: IntArray)

private const val GAP_MS = 60L
private const val HARDEST = 255

/**
 * What the motor does for [touch], or null when it stays still. One that cannot be told how hard to turn
 * ([fine] false) gets longer pulses instead: a short one ends before it has spun up.
 */
@Suppress("MagicNumber", "CyclomaticComplexMethod")
internal fun pulseFor(touch: MobileHaptics, force: TouchForce, fine: Boolean): Pulse? {
    val (ms, hard) = when (force) {
        TouchForce.OFF -> return null
        TouchForce.LIGHT -> (if (fine) 12L else 18L) to 90
        TouchForce.MEDIUM -> (if (fine) 18L else 28L) to 160
        TouchForce.STRONG -> (if (fine) 26L else 42L) to HARDEST
    }
    fun one(share: Float) = Pulse(longArrayOf(0L, (ms * share).toLong()), intArrayOf(0, hard))
    fun two(share: Float) = (ms * share).toLong().let { Pulse(longArrayOf(0L, it, GAP_MS, it), intArrayOf(0, hard, 0, hard)) }
    return when (touch) {
        MobileHaptics.TICK, MobileHaptics.OFF -> one(1f)
        MobileHaptics.PRESS, MobileHaptics.ON -> one(1.5f)
        MobileHaptics.DONE -> two(1.2f)
        MobileHaptics.FAIL -> two(2.5f)
    }
}

/** The viewer's own strength of touch vibration, on this phone. */
internal object TouchPrefs {
    private const val FILE = "phone_touch"
    private const val KEY = "force"
    private var prefs: SharedPreferences? = null
    var force by mutableStateOf(TouchForce.LIGHT)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val file = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        force = TouchForce.entries.firstOrNull { it.name == file.getString(KEY, null) } ?: TouchForce.LIGHT
    }

    fun set(value: TouchForce) {
        force = value
        prefs?.edit()?.putString(KEY, value.name)?.apply()
    }
}

/**
 * The motor itself, not the view's own feedback: that one is silent wherever the phone's touch vibration is off,
 * and many phones come with it off. A device without a motor does nothing.
 */
private class TouchMotor(context: Context) {
    private val motor: Vibrator? = motorOf(context)?.takeIf { it.hasVibrator() }
    private val fine = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && motor?.hasAmplitudeControl() == true

    fun play(touch: MobileHaptics) {
        val to = motor ?: return
        val pulse = pulseFor(touch, TouchPrefs.force, fine) ?: return
        // A maker's own service may refuse: a button works without its tremble.
        runCatching { send(to, pulse) }
    }

    // Told to be a media effect: as a touch, or with nothing said, it falls under the system's switch again.
    @Suppress("DEPRECATION")
    private fun send(to: Vibrator, pulse: Pulse) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            to.vibrate(pulse.timings, -1, asMedia)
            return
        }
        val effect = if (fine) VibrationEffect.createWaveform(pulse.timings, pulse.amplitudes, -1) else VibrationEffect.createWaveform(pulse.timings, -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            to.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
        } else {
            to.vibrate(effect, asMedia)
        }
    }

    private companion object {
        val asMedia: AudioAttributes by lazy {
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        }

        @Suppress("DEPRECATION")
        fun motorOf(context: Context): Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
    }
}

/** One motor for the app, looked for at the first touch: every row of a list asked the system for its own as it came. */
private object AppMotor {
    private var motor: TouchMotor? = null

    fun of(context: Context): TouchMotor = motor ?: TouchMotor(context).also { motor = it }
}

@Composable
internal fun rememberTouch(): (MobileHaptics) -> Unit {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        TouchPrefs.init(context);
        { touch: MobileHaptics -> AppMotor.of(context).play(touch) }
    }
}

/** The toolkit's own feedback, a long touch above all, goes the same way. A window of its own needs it again. */
@Composable
internal fun FeltTouches(content: @Composable () -> Unit) {
    val feel = rememberTouch()
    val feedback = remember(feel) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) =
                feel(if (hapticFeedbackType == HapticFeedbackType.LongPress) MobileHaptics.PRESS else MobileHaptics.TICK)
        }
    }
    CompositionLocalProvider(LocalHapticFeedback provides feedback, content = content)
}

/** [action] that is also felt. */
@Composable
internal fun felt(touch: MobileHaptics = MobileHaptics.TICK, action: () -> Unit): () -> Unit {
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
internal fun FeelOnce(touch: MobileHaptics) {
    val feel = rememberTouch()
    LaunchedEffect(Unit) { feel(touch) }
}
