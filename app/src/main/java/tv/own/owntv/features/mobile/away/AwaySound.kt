@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.away

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tv.own.owntv.device.Device
import tv.own.owntv.player.PlaybackEngines
import tv.own.owntv.player.PlaybackSession
import tv.own.owntv.ui.theme.HomePrefs
import tv.own.owntv.ui.theme.Leaving

/**
 * Settings › When I leave the app › Sound only: what plays goes on without its picture, held by [SoundService].
 * Only on a phone or a tablet. Main thread only, like the engines.
 */
internal class AwaySound(
    private val context: Context,
    private val engines: PlaybackEngines,
    private val session: PlaybackSession,
) {
    var player: AwayPlayer? = null

    private val _on = MutableStateFlow(false)

    /** The service follows it and goes by itself: stopped from here before it has shown its notification, it crashes. */
    val on: StateFlow<Boolean> = _on.asStateFlow()

    /** The sound goes on now, or will once the app is left. */
    fun wanted(): Boolean = _on.value || (Device.mobile && HomePrefs.leaving == Leaving.SOUND && heard())

    private fun heard(): Boolean {
        val engine = player?.now() ?: return false
        return sounds(engine.isPlaying.value, engine.buffering.value, engine.error.value != null, session.interrupted)
    }

    /** The app is off screen: true when the sound goes on, false when everything is to stop as usual. */
    fun leave(): Boolean {
        if (_on.value || !wanted()) return _on.value
        _on.value = true
        val started = runCatching { ContextCompat.startForegroundService(context, Intent(context, SoundService::class.java)) }
            .onFailure { Log.w(TAG, "the sound cannot go on", it) }.isSuccess
        if (started) engines.onSoundAlone(true) else _on.value = false
        return started
    }

    /** Back in front, or nothing plays any more. */
    fun back() {
        if (!_on.value) return
        _on.value = false
        engines.onSoundAlone(false)
    }

    /** Left paused for long, or not allowed to go on: as if the app had been left with "Stop". */
    fun letGo() {
        if (!_on.value) return
        engines.onAppBackgrounded()
        back()
    }

    /** Close in the notification, or the app swiped away. */
    fun close() {
        player?.close()
        session.attach(null)
        letGo()
    }

    private companion object {
        const val TAG = "AwaySound"
    }
}
