package tv.own.owntv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * What [governor] decides, shown to the screen only at rest. Switching animations makes much of the screen anew: done
 * in the middle of a scroll, it was one more jerk on the box that has just been found slow.
 */
internal class MotionWatch(private val now: () -> Long, private val governor: MotionGovernor) {
    var throttled = governor.throttled
        private set
    private var pressedAt = Long.MIN_VALUE / 2

    /** Nothing more will change. */
    val isDone: Boolean get() = governor.isDone && throttled == governor.throttled

    /** Nothing has moved for a while, and all that was decided is shown. */
    val isQuiet: Boolean get() = throttled == governor.throttled && now() - pressedAt >= QUIET_MS

    /** A key or a finger: what it moves is on its way for a while. */
    fun onInput() {
        pressedAt = now()
    }

    fun rest() = governor.rest()

    /** Feed one frame gap; returns what has just been decided, null when nothing. */
    fun onFrameGap(gapMs: Long, limitMs: Long = JankJudge.JANKY_MS): Boolean? {
        if (governor.throttled != throttled) {
            if (now() - pressedAt >= REST_MS) throttled = governor.throttled
            return null
        }
        return if (governor.onFrameGap(gapMs, limitMs)) governor.throttled else null
    }

    companion object {
        const val REST_MS = 1_500L
        const val QUIET_MS = 2_000L
    }
}

/** While a video takes the whole screen its frames are not the app's: nobody watches them. */
@Composable
internal fun videoOnWholeScreen() = DisposableEffect(Unit) {
    MotionPrefs.videoOnWhole(true)
    onDispose { MotionPrefs.videoOnWhole(false) }
}
