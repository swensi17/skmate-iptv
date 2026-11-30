package tv.own.owntv.core.content

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Adult categories (see [AdultCategoryClassifier]) closed on every profile, not only a kids one: their groups and
 * channels stay out of every list until the profile's PIN opens them, and they close again when the app restarts.
 * [setEnabled] follows the setting (on by default); [unlock] is the PIN's answer, for this run of the app only.
 */
object AdultLock {
    @Volatile private var enabled = true
    @Volatile private var unlocked = false
    private val _locked = MutableStateFlow(true)

    /** True while adult categories are hidden from a profile that is not a kids one. */
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** Whether the lock is on at all (Settings); off, adult categories show as any other. */
    val isEnabled: Boolean get() = enabled

    fun setEnabled(on: Boolean) {
        enabled = on
        publish()
    }

    /** The PIN was right: open them until the app restarts. */
    fun unlock() {
        unlocked = true
        publish()
    }

    /** Close them again now. */
    fun lock() {
        unlocked = false
        publish()
    }

    private val _kidsProfiles = MutableStateFlow<Set<Long>>(emptySet())

    /** Ids of the kids profiles, kept current by the app: adults are hidden from them whatever the lock says. */
    val kidsProfiles: StateFlow<Set<Long>> = _kidsProfiles.asStateFlow()

    fun setKidsProfiles(ids: Set<Long>) {
        _kidsProfiles.value = ids
    }

    private fun publish() {
        _locked.value = enabled && !unlocked
    }

    /** What opens an older lock set up without a PIN of its own, on a profile that has none. */
    const val DEFAULT_PIN = "0000"

    /** Whether [pin] opens the lock: the 18+ PIN when one was set; else the profile's, else [DEFAULT_PIN]. */
    fun matches(pin: String, adultPinHash: String?, profilePinHash: String?): Boolean {
        val stored = adultPinHash?.takeIf { it.isNotBlank() } ?: profilePinHash?.takeIf { it.isNotBlank() }
        return if (stored == null) pin == DEFAULT_PIN else tv.own.owntv.core.util.Pin.verify(pin, stored)
    }

    /** "Forgot the PIN": how long the app has to be on before the lock goes. */
    const val RESET_MS = 24L * 3_600_000L

    /** The step that time is counted down by. */
    const val RESET_TICK_MS = 5L * 60_000L

    /**
     * What is left after [elapsedMs] of a clock that setting the TV's time cannot move. One step never counts
     * for more than a tick, so a box that slept does not count the night.
     */
    fun resetLeftAfter(leftMs: Long, elapsedMs: Long): Long =
        (leftMs - elapsedMs.coerceIn(0L, RESET_TICK_MS)).coerceAtLeast(0L)
}
