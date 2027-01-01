@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import tv.own.owntv.MainActivity

/** The phone's own brightness and volume, as levels from 0 to 1. */
internal class ScreenControl(private val activity: Activity?, context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val resolver = context.contentResolver

    var brightness: Float
        get() {
            val own = activity?.window?.attributes?.screenBrightness ?: -1f
            return if (own >= 0f) own else systemBrightness()
        }
        set(value) = setWindowBrightness(value.coerceIn(MIN_BRIGHTNESS, 1f))

    /** Hands the brightness back to the system: it was chosen for the picture, not for the lists. */
    fun releaseBrightness() = setWindowBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)

    private fun setWindowBrightness(value: Float) {
        val window = activity?.window ?: return
        window.attributes = window.attributes.apply { screenBrightness = value }
    }

    private fun systemBrightness(): Float = runCatching {
        Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS) / SYSTEM_MAX
    }.getOrDefault(UNKNOWN).coerceIn(0f, 1f)

    var volume: Float
        get() = audio.getStreamVolume(STREAM).toFloat() / audio.getStreamMaxVolume(STREAM).coerceAtLeast(1)
        set(value) {
            // A volume locked by the system (do not disturb) refuses; the picture goes on.
            runCatching { audio.setStreamVolume(STREAM, PlayerGestures.volumeStep(value, audio.getStreamMaxVolume(STREAM)), 0) }
        }

    private companion object {
        const val STREAM = AudioManager.STREAM_MUSIC
        const val SYSTEM_MAX = 255f
        const val UNKNOWN = 0.5f
        const val MIN_BRIGHTNESS = 0.01f
    }
}

@Composable
internal fun rememberScreenControl(): ScreenControl {
    val context = LocalContext.current
    return remember(context) { ScreenControl(MainActivity.from(context), context.applicationContext) }
}

/**
 * How the screen is held for an open player. [turns]: the whole screen was asked for on a phone, which then lies on its
 * side even while its rotation is locked. Another [way] of the viewer's own is held as long as [obeys].
 */
internal fun orientationOf(way: ScreenTurn, turns: Boolean, obeys: Boolean): Int = when {
    obeys && way == ScreenTurn.UPRIGHT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    (obeys && way == ScreenTurn.SIDEWAYS) || turns -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
}

/**
 * The full screen: no system bars, and the screen held by [orientation], see [orientationOf].
 * Everything goes back as it was when the picture leaves full screen.
 */
@Composable
internal fun FullScreenEffect(full: Boolean, orientation: Int, screen: ScreenControl) {
    val view = LocalView.current
    val activity = MainActivity.from(LocalContext.current)
    LaunchedEffect(orientation) { activity?.requestedOrientation = orientation }
    val bars = remember(activity, view) { activity?.window?.let { WindowCompat.getInsetsController(it, view) } }
    // A sheet over the picture brings the bars out on older Android: they go again once it is closed.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(full, focused) {
        if (full && focused) {
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(full) { if (full && ScreenPrefs.ownBrightness) screen.brightness = ScreenPrefs.brightness }
    DisposableEffect(full) {
        onDispose {
            if (full) {
                bars?.show(WindowInsetsCompat.Type.systemBars())
                screen.releaseBrightness()
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}

/**
 * The button turned the picture; once the phone itself is held sideways its own rotation keeps it so, and
 * [onSideways] hands it over. Then turning the phone upright, or one Back, leaves the full screen.
 */
@Composable
internal fun HeldSidewaysEffect(watch: Boolean, onSideways: () -> Unit) {
    val context = LocalContext.current
    val handOver by rememberUpdatedState(onSideways)
    DisposableEffect(watch) {
        val turns = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        val listener = object : OrientationEventListener(context.applicationContext) {
            override fun onOrientationChanged(degrees: Int) {
                if (PlayerGestures.heldSideways(degrees)) handOver()
            }
        }
        if (watch && turns && listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }
}
