package tv.own.owntv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlin.math.abs

/**
 * Whether the box keeps up with what moves. One opening of the app gives one answer at the most, several of them hours
 * apart decide, and what was decided is seen at the next opening: nothing changes before the viewer's eyes. A strong
 * box lost its animations for good to the half a minute in which the first playlist was read.
 *
 * Times: [Clock.up] runs while the device is on, [Clock.wall] is the date, kept from one start to the next.
 */
internal class MotionWatch(
    var memory: MotionMemory = MotionMemory(),
    private val load: MotionLoad = MotionLoad(),
    private val updatedAt: Long = 0L,
) {
    data class Clock(val up: Long, val wall: Long)

    private var opening = MotionOpening()

    /** The app comes on screen: a new opening, and maybe the day to try the animations again. */
    fun open(at: Clock) {
        opening = MotionOpening()
        memory = memory.opened(at.wall)
    }

    /** What was seen before a pause in the watch says nothing of what comes after it. */
    fun rest() = opening.rest()

    /**
     * Frames say something of the box only when it is not busy with work of its own, and once the system has had a
     * night to compile what was installed.
     */
    fun isFair(at: Clock): Boolean =
        !memory.isOff && !opening.isDone && load.isCalm(at.up) && at.wall - updatedAt !in 0 until COMPILED_MS

    /** Feed one frame gap; returns true when this opening has given its answer and [memory] is to be stored. */
    fun onFrameGap(gapMs: Long, limitMs: Long, at: Clock): Boolean {
        if (!isFair(at)) {
            rest()
            return false
        }
        val isSlow = opening.onFrameGap(gapMs, limitMs) ?: return false
        val before = memory
        memory = memory.after(isSlow, at.wall)
        return memory != before
    }

    private companion object {
        const val COMPILED_MS = 24 * 3_600_000L
    }
}

/** The frames of one opening of the app: [WINDOWS] windows of them, and one answer. */
internal class MotionOpening {
    private val judge = JankJudge()
    private var windows = 0
    private var slow = 0

    var isDone = false
        private set

    fun rest() = judge.reset()

    /** Whether the box is slow, once it is clear; null until then, and for good after it. */
    fun onFrameGap(gapMs: Long, limitMs: Long = JankJudge.JANKY_MS): Boolean? {
        val verdict = if (isDone) JankJudge.Verdict.NONE else judge.onFrameGap(gapMs, limitMs)
        if (verdict != JankJudge.Verdict.NONE) windows++
        if (verdict == JankJudge.Verdict.SLOW) slow++
        return if (windows < WINDOWS) null else answer()
    }

    private fun answer(): Boolean? {
        val isSlow = when {
            slow >= SLOW_WINDOWS -> true
            slow == 0 -> false
            else -> null
        }
        isDone = isSlow != null
        windows = 0
        slow = 0
        return isSlow
    }

    private companion object {
        const val WINDOWS = 3
        const val SLOW_WINDOWS = 2
    }
}

/**
 * What was seen in the openings so far. [slow] of them, a smooth one taking one back; the last answer at [judgedAt];
 * animations off since [offSince], 0 while they are on; tried again [tries] times since the box was last found good.
 */
internal data class MotionMemory(
    val slow: Int = 0,
    val judgedAt: Long = 0L,
    val offSince: Long = 0L,
    val tries: Int = 0,
) {
    val isOff: Boolean get() = offSince > 0L

    fun after(isSlow: Boolean, now: Long): MotionMemory = when {
        // Two answers of one evening are one: the same guide being read, the same busy network.
        isOff || abs(now - judgedAt) < APART_MS -> this
        isSlow && slow + 1 >= ENOUGH -> copy(slow = ENOUGH, judgedAt = now, offSince = now)
        isSlow -> copy(slow = slow + 1, judgedAt = now)
        slow <= 1 -> MotionMemory(judgedAt = now)
        else -> copy(slow = slow - 1, judgedAt = now)
    }

    /**
     * Days after they went off the animations are tried for one opening. One slow answer ends the trial, and the next
     * one is twice as far; two good ones and the box is trusted again.
     */
    fun opened(now: Long): MotionMemory =
        if (isOff && now - offSince >= (TRY_AGAIN_MS shl tries.coerceIn(0, LONGEST))) {
            copy(slow = ENOUGH - 1, offSince = 0L, tries = tries + 1)
        } else {
            this
        }

    companion object {
        const val ENOUGH = 3
        const val APART_MS = 3 * 3_600_000L
        const val TRY_AGAIN_MS = 3 * 24 * 3_600_000L

        /** Three days, six, twelve, and twenty four from then on. */
        private const val LONGEST = 3
    }
}

/** While a video takes the whole screen its frames are not the app's: nobody watches them. */
@Composable
internal fun videoOnWholeScreen() = DisposableEffect(Unit) {
    MotionPrefs.videoOnWhole(true)
    onDispose { MotionPrefs.videoOnWhole(false) }
}
