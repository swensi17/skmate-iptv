package tv.own.owntv.device

import tv.own.owntv.R

/** Which interface the app draws. */
enum class DeviceKind { TV, TABLET, PHONE }

/** Settings › Interface: decided by the device itself, or named by the viewer. */
enum class DeviceMode { AUTO, TV, PHONE }

/**
 * What the device says about itself. Boxes run a phone's system without the TV marks and some even claim
 * a touchscreen, so no single answer is trusted: see [deviceKind].
 */
data class DeviceTraits(
    /** The system calls itself a television, or has the TV launcher. */
    val television: Boolean,
    /** A touch panel is really attached (an input device, not only a feature in the build). */
    val touchPanel: Boolean,
    val battery: Boolean,
    /** Hand-held devices all have one; a box on a shelf has nothing to measure. */
    val accelerometer: Boolean,
    /** The system says it runs a car. Most head units do not: they answer as a box does. */
    val car: Boolean,
    val smallestWidthDp: Int,
)

/** The narrowest side a tablet (or an unfolded phone) starts from. */
const val TABLET_WIDTH_DP = 600

/**
 * The one place that tells a phone, a tablet and a TV apart. In doubt it is a TV: the TV interface works
 * with a remote and with a finger, the touch one is useless without a touch panel. The first touch then asks.
 */
fun deviceKind(traits: DeviceTraits, mode: DeviceMode): DeviceKind {
    val handHeld = !traits.television && traits.touchPanel && traits.battery && traits.accelerometer
    val inCar = !traits.television && traits.touchPanel && traits.car
    val touchUi = when (mode) {
        DeviceMode.AUTO -> handHeld || inCar
        DeviceMode.TV -> false
        DeviceMode.PHONE -> true
    }
    return when {
        !touchUi -> DeviceKind.TV
        traits.smallestWidthDp >= TABLET_WIDTH_DP -> DeviceKind.TABLET
        else -> DeviceKind.PHONE
    }
}

/** What the choice is called in Settings. */
internal fun DeviceMode.label(): Int = when (this) {
    DeviceMode.AUTO -> R.string.settings_auto
    DeviceMode.TV -> R.string.settings_device_tv
    DeviceMode.PHONE -> R.string.settings_device_phone
}
