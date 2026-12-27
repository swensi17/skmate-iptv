@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.away

import android.app.AppOpsManager
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.util.Log
import android.util.Rational
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import tv.own.owntv.MainActivity
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.ui.theme.HomePrefs
import tv.own.owntv.ui.theme.Leaving

/** What plays, told to everything that goes on once the app is left: the small window and the sound alone. */
@Composable
internal fun AwayEffects(playback: MobilePlayback) {
    val away = koinInject<AwaySound>()
    val groups = koinInject<CategoryDao>()
    val player = remember(playback) { PhoneAway(playback, groups) }
    DisposableEffect(player) {
        away.player = player
        onDispose { if (away.player === player) away.player = null }
    }
    val activity = MainActivity.from(LocalContext.current)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null && activity.hasCorner()) {
        LaunchedEffect(activity, player) { CornerWindow(activity).follow(player) }
    }
}

/** Whether this device has a small window at all: phones with little memory do not. */
internal fun Context.hasCorner(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** The system's own switch of the small window for this app: turned off there, the window never comes and nobody says why. */
internal fun Context.allowCorner() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !cornerRefused()) return
    val page = Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", Uri.parse("package:$packageName"))
    runCatching { startActivity(page) }.onFailure { Log.w(TAG, "no page for the small window", it) }
}

@Suppress("DEPRECATION")
@RequiresApi(Build.VERSION_CODES.O)
private fun Context.cornerRefused(): Boolean {
    val ops = getSystemService(AppOpsManager::class.java)
    val mode = runCatching { ops?.checkOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), packageName) }.getOrNull()
    return mode == AppOpsManager.MODE_IGNORED || mode == AppOpsManager.MODE_ERRORED
}

private const val TAG = "CornerWindow"

/** The phone's small window: the picture's own shape, three buttons, and from Android 12 the system opens it by itself. */
@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalCoroutinesApi::class)
private class CornerWindow(private val activity: MainActivity) {
    private data class Look(val aspect: Float?, val playing: Boolean, val opens: Boolean, val steps: Boolean)

    private var look: Look? = null

    suspend fun follow(player: AwayPlayer) {
        activity.shrink = ::enter
        try {
            looks(player).collect {
                look = it
                runCatching { activity.setPictureInPictureParams(params(it)) }.onFailure { e -> Log.w(TAG, "the window's look was refused", e) }
            }
        } finally {
            activity.shrink = null
            runCatching { activity.setPictureInPictureParams(params(Look(null, playing = false, opens = false, steps = false))) }
        }
    }

    private fun looks(player: AwayPlayer): Flow<Look> {
        val wanted = snapshotFlow { HomePrefs.leaving == Leaving.WINDOW }
        val steps = player.cards.map { it.steps }.distinctUntilChanged()
        return player.engine.flatMapLatest { engine ->
            if (engine == null) return@flatMapLatest flowOf(Look(null, playing = false, opens = false, steps = false))
            combine(player.aspect, heard(engine), wanted, steps) { aspect, on, window, step -> Look(aspect, on, on && window, step) }
        }.distinctUntilChanged()
    }

    private fun heard(engine: PlaybackEngine): Flow<Boolean> =
        combine(engine.isPlaying, engine.buffering, engine.error) { on, waits, error -> sounds(on, waits, error != null, false) }

    /** Android 8 to 11, and Back pressed twice. True when the window is there. */
    private fun enter(): Boolean {
        val now = look?.takeIf { it.opens } ?: return false
        return runCatching { activity.enterPictureInPictureMode(params(now)) }
            .onFailure { Log.w(TAG, "could not enter Picture-in-Picture", it) }.getOrDefault(false)
    }

    private fun params(look: Look): PictureInPictureParams {
        val (width, height) = cornerRatio(look.aspect)
        val buttons = listOfNotNull(
            AwayButton.PREVIOUS.takeIf { look.steps }, if (look.playing) AwayButton.PAUSE else AwayButton.PLAY,
            AwayButton.NEXT.takeIf { look.steps },
        )
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(width, height))
            .setActions(buttons.map(::action))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) params.setAutoEnterEnabled(look.opens)
        return params.build()
    }

    private fun action(button: AwayButton): RemoteAction {
        val label = activity.getString(button.label)
        return RemoteAction(button.picture(activity), label, label, button.press(activity))
    }
}
