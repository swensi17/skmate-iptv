package tv.own.owntv.autostart

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.BatteryManager
import androidx.core.content.ContextCompat

/**
 * Whether the app closes now that the box went to sleep. Asked again after any wait, so a box woken meanwhile
 * keeps its app; the wizard is not closed half-way, what was typed there would be lost.
 */
internal fun closesOnSleep(enabled: Boolean, onTv: Boolean, screenOn: Boolean, wizardOpen: Boolean): Boolean =
    enabled && onTv && !screenOn && !wizardOpen

/**
 * A TV or a box, told from a phone or a tablet: on those the screen goes off every minute, and closing the app each
 * time makes no sense. Cheap boxes run a phone's system without the TV marks, so no touch or no battery is enough.
 */
internal fun sleepsLikeTv(tvSystem: Boolean, touch: Boolean, battery: Boolean): Boolean = tvSystem || !touch || !battery

/** [sleepsLikeTv] for this device. */
internal fun Context.sleepsLikeTv(): Boolean {
    val config = resources.configuration
    val tvMode = config.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    val battery = runCatching {
        ContextCompat.registerReceiver(
            applicationContext, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }.getOrNull()
    return sleepsLikeTv(
        tvSystem = tvMode || packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK),
        touch = config.touchscreen != Configuration.TOUCHSCREEN_NOTOUCH,
        battery = battery?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) ?: true,
    )
}
