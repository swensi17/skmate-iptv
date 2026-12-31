package tv.own.owntv.features.mobile

import tv.own.owntv.ui.theme.DevicePerf

/** The look of the screens of a test, as picked by the viewer. */
internal fun lookOf(isLight: Boolean) = DevicePerf.pick(if (isLight) DevicePerf.Look.LIGHT else DevicePerf.Look.FULL)
