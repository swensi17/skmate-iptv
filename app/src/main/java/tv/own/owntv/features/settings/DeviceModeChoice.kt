package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.device.Device
import tv.own.owntv.device.DeviceMode
import tv.own.owntv.device.label

internal class DeviceModeChoice(val title: String, val line: String, val value: String, val next: () -> Unit)

/**
 * The way back to the touch interface for a phone or a tablet that shows the TV one. Null on anything without a
 * touch panel: a TV has nothing to choose, and the touch interface there could not be left with a remote.
 */
@Composable
internal fun deviceModeChoice(): DeviceModeChoice? {
    if (!Device.touch) return null
    val context = LocalContext.current
    val next = DeviceMode.entries[(Device.mode.ordinal + 1) % DeviceMode.entries.size]
    return DeviceModeChoice(
        stringResource(R.string.settings_device_mode), stringResource(R.string.settings_device_mode_description),
        stringResource(Device.mode.label()),
    ) { Device.choose(context, next) }
}
