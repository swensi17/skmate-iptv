package tv.own.owntv.features.mobile.away

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import kotlinx.coroutines.delay

/** The processor and the Wi-Fi stay awake while something sounds with the screen off, and not a moment longer. */
internal class SoundLocks(context: Context) {
    private val app = context.applicationContext
    private val power = (app.getSystemService(Context.POWER_SERVICE) as? PowerManager)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SkMate:sound")?.apply { setReferenceCounted(false) }

    // The low latency mode works only with the screen on, so it is the older one here.
    @Suppress("DEPRECATION")
    private val wifi = (app.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
        ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SkMate:sound")?.apply { setReferenceCounted(false) }

    /** Until cancelled. The time given to the lock is only for a release that never came. */
    suspend fun hold() {
        try {
            while (true) {
                runCatching { power?.acquire(HOLD_MS) }
                runCatching { wifi?.acquire() }
                delay(HOLD_MS / 2)
            }
        } finally {
            runCatching { if (power?.isHeld == true) power.release() }
            runCatching { if (wifi?.isHeld == true) wifi.release() }
        }
    }

    private companion object {
        const val HOLD_MS = 20 * 60_000L
    }
}
