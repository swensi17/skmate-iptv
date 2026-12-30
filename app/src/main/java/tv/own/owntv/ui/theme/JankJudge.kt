package tv.own.owntv.ui.theme

/**
 * Decides from the gaps between frames whether the screen keeps up, so the app can stop animating on a
 * television that cannot. Pure arithmetic on numbers it is handed.
 *
 * A gap above [limitFor] is a missed frame: two refreshes of the screen as it runs now, [JANKY_MS] at the least. A
 * screen of 24 Hz, as a film may set it, was held for a slow box; and by the refresh alone a phone of 120 Hz that keeps
 * a steady 60 would be one. A gap above [IDLE_MS] is the screen
 * having had nothing to draw, not a slow frame, and is ignored. Every [WINDOW] frames the share of missed
 * ones is judged: [SLOW_SHARE] or more is slow, [SMOOTH_SHARE] or less is smooth, in between says nothing.
 */
internal class JankJudge {
    enum class Verdict { NONE, SLOW, SMOOTH }

    private var frames = 0
    private var janky = 0

    fun onFrameGap(gapMs: Long, limitMs: Long = JANKY_MS): Verdict {
        if (gapMs <= 0 || gapMs > IDLE_MS) return Verdict.NONE
        frames++
        if (gapMs > limitMs) janky++
        return if (frames < WINDOW) Verdict.NONE else verdict()
    }

    private fun verdict(): Verdict {
        val share = janky.toFloat() / frames
        frames = 0; janky = 0
        return when {
            share >= SLOW_SHARE -> Verdict.SLOW
            share <= SMOOTH_SHARE -> Verdict.SMOOTH
            else -> Verdict.NONE
        }
    }

    fun reset() { frames = 0; janky = 0 }

    companion object {
        const val WINDOW = 30
        const val JANKY_MS = 34L
        const val IDLE_MS = 400L
        const val SLOW_SHARE = 0.20f
        const val SMOOTH_SHARE = 0.03f
        private const val REFRESHES = 2.04f
        private const val SECOND_MS = 1_000f

        /** The gap from which a frame is missed on a screen of [hz]. */
        fun limitFor(hz: Float): Long =
            if (hz > 0f) maxOf(JANKY_MS, (REFRESHES * SECOND_MS / hz).toLong()) else JANKY_MS
    }
}

/**
 * The self-adjusting part of the animation switch. Two slow windows in a row switch animations off, for good: tried
 * again every now and then, they went on and off before the viewer's eyes.
 */
internal class MotionGovernor(startThrottled: Boolean = false) {
    private val judge = JankJudge()
    var throttled = startThrottled
        private set
    private var slowInARow = 0

    /** What was seen before a pause in the watch says nothing of what comes after it. */
    fun rest() {
        judge.reset()
        slowInARow = 0
    }

    /** Feed one frame gap; returns true when it is the one that switched animations off. */
    fun onFrameGap(gapMs: Long, limitMs: Long = JankJudge.JANKY_MS): Boolean {
        if (throttled) return false
        when (judge.onFrameGap(gapMs, limitMs)) {
            JankJudge.Verdict.SLOW -> slowInARow++
            JankJudge.Verdict.SMOOTH -> slowInARow = 0
            JankJudge.Verdict.NONE -> Unit
        }
        throttled = slowInARow >= SLOW_IN_A_ROW
        return throttled
    }

    private companion object {
        const val SLOW_IN_A_ROW = 2
    }
}
