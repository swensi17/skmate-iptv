package tv.own.owntv.player

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.os.Build
import android.util.Log
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Every playback engine an app holds, so the app's lifecycle reaches all of them from one call
 * instead of a hand-kept list per app — the list that forgot the Multiview pool on Home, and that
 * never reached the ExoPlayer engines on memory pressure at all.
 *
 * - [onTrimMemory] is for every host: memory pressure means the same thing on a phone and a TV.
 * - [onAppBackgrounded] / [onAppForegrounded] are the **television's** policy — an IPTV box has no
 *   background playback, so Home or the screensaver frees every stream and brings it back after. A
 *   phone plays on with the screen off by design and keeps its own, finer policy; it must not call these.
 *
 * Main thread only, like the engines.
 */
@UnstableApi
class PlaybackEngines(
    private val player: OwnTVPlayer,
    private val livePreview: LivePreviewEngine,
    private val pool: LiveEnginePool,
    private val heroPreview: HeroPreviewEngine? = null,
) {

    /** How hard the OS is squeezing, from an `onTrimMemory` level. */
    enum class Pressure { NONE, LOW, CRITICAL }

    /** Where the app is, for a television: in front, off screen, on a sleeping box, or closed. */
    private enum class Place { FRONT, AWAY, ASLEEP, CLOSED }

    private val place = MutableStateFlow(Place.FRONT)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        // A stream whose link was still being fetched when the app left the screen starts after everything was
        // stopped, and played on in the dark. Posted, never inside the engine's own play().
        scope.launch(Dispatchers.Main) {
            val hero = heroPreview?.state?.map { it == HeroPreviewEngine.State.PLAYING } ?: flowOf(false)
            combine(player.isPlaying, livePreview.isPlaying, hero, place) { a, b, c, _ -> a || b || c }
                .collect { playing -> if (playing) letGo() }
        }
        // From Android 14 the RUNNING_* trim levels are no longer delivered, so the only pressure
        // signal left is asking. Polled only while something plays; older Android keeps the callback.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            scope.launch {
                combine(player.isPlaying, livePreview.isPlaying, pool.inUse) { a, b, c -> a || b || c }
                    .distinctUntilChanged()
                    .collectLatest { playing -> if (playing) pollMemory() }
            }
        }
    }

    private suspend fun pollMemory() {
        val am = player.appContext.getSystemService(ActivityManager::class.java) ?: return
        val info = ActivityManager.MemoryInfo()
        var applied = Pressure.NONE
        Log.i(TAG, "memory poll on")
        try {
            while (true) {
                am.getMemoryInfo(info)
                val pressure = pressureOf(info.lowMemory, info.availMem, info.threshold)
                // Once per pressure episode: act when it rises, re-arm when it is over.
                if (pressure > applied) {
                    Log.i(TAG, "memory pressure $pressure avail=${info.availMem shr 20}MiB threshold=${info.threshold shr 20}MiB")
                    applyPressure(pressure)
                }
                applied = if (pressure == Pressure.NONE) Pressure.NONE else maxOf(applied, pressure)
                delay(MEMORY_POLL_MS)
            }
        } finally {
            Log.i(TAG, "memory poll off")
        }
    }

    /** Forward `Application.onTrimMemory`. Levels that only mean "the UI is hidden" are ignored. */
    fun onTrimMemory(level: Int) = applyPressure(pressureOf(level))

    private fun applyPressure(pressure: Pressure) {
        if (pressure == Pressure.NONE) return
        player.onTrimMemory()
        if (pressure == Pressure.CRITICAL) {
            livePreview.onMemoryPressure()
            pool.onMemoryPressure()
        }
    }

    /** Television: Home / screensaver / another app. Every engine remembers what it had and frees it. */
    fun onAppBackgrounded() {
        // A box going to sleep stops the activity too: that must not turn "asleep" back into "in the background".
        if (place.value == Place.FRONT) place.value = Place.AWAY
        letGo()
    }

    /**
     * Television: the box went to sleep. As [onAppBackgrounded], and what that one keeps for a quick return (an
     * archive, a copy being saved) is let go as well: a night is not a quick return. Waking opens it where it was.
     */
    fun onAppAsleep() {
        if (place.value != Place.CLOSED) place.value = Place.ASLEEP
        letGo()
    }

    /** Television: the viewer left the app. Nothing is kept to come back to; the process may live on. */
    fun onAppClosed() {
        place.value = Place.CLOSED
        letGo()
    }

    /** Phone: off screen the sound alone goes on, with no picture decoded; back in front the picture joins it. */
    fun onSoundAlone(on: Boolean) {
        player.setSoundAlone(on)
        livePreview.setSoundAlone(on)
    }

    /** Stops every engine the way the current [place] asks for; nothing to do while the app is in front. */
    private fun letGo() {
        when (place.value) {
            Place.FRONT -> return
            Place.AWAY -> {
                player.onAppBackgrounded()
                livePreview.onAppBackgrounded()
                pool.onAppBackgrounded()
            }
            Place.ASLEEP -> {
                player.onAppBackgrounded()
                livePreview.onAppAsleep()
                pool.onAppAsleep()
            }
            Place.CLOSED -> {
                if (player.hasActiveStream) player.stop()
                player.discardBackgroundRestore()
                livePreview.onAppBackgrounded()
                livePreview.stop()
                pool.onAppAsleep() // the Multiview screen frees its engines itself as it goes
            }
        }
        heroPreview?.stop()
    }

    /**
     * Back in front. Paired with the three above; a no-op on a fresh launch. [interrupted]: a call is on, so a live
     * channel let go meanwhile waits for its end, or for the viewer's own Play ([PlaybackSession.interrupted]).
     */
    fun onAppForegrounded(interrupted: Boolean = false) {
        if (place.value == Place.FRONT) return
        place.value = Place.FRONT
        player.onAppForegrounded(interrupted)
        livePreview.onAppForegrounded(interrupted)
        pool.onAppForegrounded()
    }

    companion object {
        /**
         * `RUNNING_LOW` shrinks mpv's cache; `RUNNING_CRITICAL` and `COMPLETE` also move the ExoPlayer
         * engines to the low-RAM buffer. `UI_HIDDEN` fires on every Home press and is deliberately
         * not pressure — it used to trim mpv's cache for the rest of the session. `BACKGROUND` and
         * `MODERATE` arrive while nothing is playing (the television frees its streams on Home).
         */
        @Suppress("DEPRECATION") // the RUNNING_* levels are still the only signal on older TV builds
        fun pressureOf(level: Int): Pressure = when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL, ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> Pressure.CRITICAL
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> Pressure.LOW
            else -> Pressure.NONE
        }

        /**
         * The Android 14+ form, from `ActivityManager.MemoryInfo`: at or below the kill threshold
         * (`lowMemory`) is CRITICAL, within one more threshold of it is LOW — the same two steps the
         * trim levels gave.
         */
        fun pressureOf(lowMemory: Boolean, availMem: Long, threshold: Long): Pressure = when {
            lowMemory || availMem <= threshold -> Pressure.CRITICAL
            availMem <= threshold * 2 -> Pressure.LOW
            else -> Pressure.NONE
        }

        private const val MEMORY_POLL_MS = 5_000L
        private const val TAG = "OwnTV-Memory"
    }
}
