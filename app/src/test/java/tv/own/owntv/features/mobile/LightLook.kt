package tv.own.owntv.features.mobile

import android.app.ActivityManager
import android.content.Context
import org.robolectric.Shadows.shadowOf
import tv.own.owntv.ui.theme.DevicePerf

/** Makes the phone of a test a weak one, or a strong one: the look follows it. */
internal fun lookOf(context: Context, isLight: Boolean) {
    val memory = ActivityManager.MemoryInfo().apply { totalMem = if (isLight) SMALL else LARGE }
    val manager = shadowOf(context.getSystemService(ActivityManager::class.java))
    manager.setMemoryInfo(memory)
    manager.setIsLowRamDevice(isLight)
    DevicePerf.init(context)
    check(DevicePerf.lite == isLight)
}

private const val SMALL = 1L shl 30
private const val LARGE = 8L shl 30
