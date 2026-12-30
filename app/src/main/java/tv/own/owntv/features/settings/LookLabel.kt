package tv.own.owntv.features.settings

import androidx.annotation.StringRes
import tv.own.owntv.R
import tv.own.owntv.ui.theme.DevicePerf

/** The name of a look in the settings of the TV and of the phone. */
@get:StringRes
internal val DevicePerf.Look.label: Int
    get() = when (this) {
        DevicePerf.Look.AUTO -> R.string.settings_auto
        DevicePerf.Look.LIGHT -> R.string.look_light
        DevicePerf.Look.FULL -> R.string.look_full
    }
