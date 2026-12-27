package tv.own.owntv.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.BatteryManager
import android.view.InputDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * This device's [DeviceKind], read once at the start and again when the choice in Settings changes.
 * A TV answers from its first mark, so nothing else is asked there.
 */
object Device {
    var mode by mutableStateOf(DeviceMode.AUTO)
        private set
    var kind by mutableStateOf(DeviceKind.TV)
        private set

    /** The touch interface: a phone or a tablet. */
    val mobile: Boolean get() = kind != DeviceKind.TV

    /** There is something to touch: only then can the viewer choose the touch interface. */
    var touch = false
        private set

    private var television = false

    /** "Do you use your finger?" is on the screen. */
    var asking by mutableStateOf(false)
        private set

    /** Nobody has chosen the interface yet, and a finger on this device would be a surprise. */
    val asksForTouch: Boolean get() = kind == DeviceKind.TV && mode == DeviceMode.AUTO && !television

    @Volatile private var ready = false

    fun init(context: Context) {
        if (ready) return
        val saved = prefs(context).getString(KEY_MODE, null)
        mode = DeviceMode.entries.firstOrNull { it.name == saved } ?: DeviceMode.AUTO
        val traits = context.traits()
        touch = traits.touchPanel
        television = traits.television
        kind = deviceKind(traits, mode)
        ready = true
    }

    fun ask() {
        asking = asksForTouch
    }

    /** The answer is the choice in Settings, so it is asked once and can be changed there. */
    fun answer(context: Context, touch: Boolean) {
        asking = false
        choose(context, if (touch) DeviceMode.PHONE else DeviceMode.TV)
    }

    fun choose(context: Context, mode: DeviceMode) {
        prefs(context).edit().putString(KEY_MODE, mode.name).apply()
        this.mode = mode
        kind = deviceKind(context.traits(), mode)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private const val FILE = "device_mode"
    private const val KEY_MODE = "mode"
}

private fun Context.traits(): DeviceTraits {
    val app = applicationContext ?: this
    val config = app.resources.configuration
    val features = app.packageManager
    val tvMode = config.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    val carMode = config.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_CAR
    val television = tvMode || features.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return DeviceTraits(
        television = television,
        touchPanel = !television && hasTouchPanel(),
        battery = !television && app.hasBattery(),
        accelerometer = !television && features.hasSystemFeature(PackageManager.FEATURE_SENSOR_ACCELEROMETER),
        car = carMode || features.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE),
        smallestWidthDp = config.smallestScreenWidthDp,
    )
}

private fun hasTouchPanel(): Boolean = InputDevice.getDeviceIds().any { id ->
    InputDevice.getDevice(id)?.supportsSource(InputDevice.SOURCE_TOUCHSCREEN) == true
}

private fun Context.hasBattery(): Boolean = runCatching {
    ContextCompat.registerReceiver(
        this, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
    )
}.getOrNull()?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) ?: true
