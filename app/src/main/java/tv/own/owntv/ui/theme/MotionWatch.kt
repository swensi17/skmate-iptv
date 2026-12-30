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

    /** Animations are off, and the screen knows it: nothing more will change. */
    val isDone: Boolean get() = throttled

    /** All that was decided is shown. */
    val isQuiet: Boolean get() = throttled == governor.throttled

    /** A key or a finger: what it moves is on its way for a while. */
    fun onInput() {
        pressedAt = now()
    }

    fun rest() = governor.rest()

    /** Feed one frame gap; returns true when it has just been decided that the box is slow. */
    fun onFrameGap(gapMs: Long, limitMs: Long = JankJudge.JANKY_MS): Boolean {
        if (isQuiet) return governor.onFrameGap(gapMs, limitMs)
        if (now() - pressedAt >= REST_MS) throttled = governor.throttled
        return false
    }

    companion object {
        const val REST_MS = 1_500L
    }
}

/** While a video takes the whole screen its frames are not the app's: nobody watches them. */
@Composable
internal fun videoOnWholeScreen() = DisposableEffect(Unit) {
    MotionPrefs.videoOnWhole(true)
    onDispose { MotionPrefs.videoOnWhole(false) }
}
