package tv.own.owntv.player

import kotlin.math.abs

/**
 * The time of a live stream, going on without a break where the stream's own clock is thrown back or ahead: at a joint
 * of two recordings, an advertisement put in, a coder started again. The system player waits for the old clock to be
 * reached once more, a minute or for good, with new pictures and sound arriving all that time.
 *
 * Between two jumps lies a stretch, all of it moved by the same time, so that picture and sound stay together. Each
 * track comes to the joint at its own moment: the first one there begins the stretch, the others join it.
 */
internal class SteadyClock(private val onJump: (byMs: Long) -> Unit = {}) {
    private class Stretch(val shiftUs: Long, var latestUs: Long) {
        fun isNear(us: Long) = abs(us - latestUs) <= NEAR_US
    }

    private val stretches = ArrayDeque<Stretch>()

    /** The stream is read from another place: what was known of its clock is no more. */
    fun reset() = stretches.clear()

    /** One track of the stream. */
    inner class Track {
        private var stretch: Stretch? = null
        private var lastUs = 0L

        /** The time to play a sample at that the stream marks with [us]. */
        fun steady(us: Long): Long {
            val now = stretch?.takeIf { it in stretches }
            val next = if (now == null) begun(us) else following(now, us)
            stretch = next
            lastUs = us
            next.latestUs = maxOf(next.latestUs, us)
            return us + next.shiftUs
        }

        private fun begun(us: Long): Stretch =
            stretches.lastOrNull { it.isNear(us) } ?: added(Stretch(stretches.lastOrNull()?.shiftUs ?: 0L, us))

        private fun following(now: Stretch, us: Long): Stretch {
            val newer = stretches.drop(stretches.indexOf(now) + 1).lastOrNull { it.isNear(us) }
            // Subtitles that were silent at the joint: the time they come back with is far from where the old piece ended.
            if (newer != null && !now.isNear(us)) return newer
            val step = us - lastUs
            val goesOn = step in -BACK_US..AHEAD_US
            // A picture that changes once in a while makes long steps of its own: the sound beside it tells the time.
            val isRare = step > 0L && us <= now.latestUs + AHEAD_US
            return if (goesOn || isRare) now else newer ?: jumped(now, us, step)
        }

        private fun jumped(now: Stretch, us: Long, step: Long): Stretch {
            onJump(step / US_IN_MS)
            return added(Stretch(now.latestUs + now.shiftUs + JOINT_US - us, us))
        }
    }

    private fun added(stretch: Stretch): Stretch {
        stretches += stretch
        if (stretches.size > KEPT) stretches.removeFirst()
        return stretch
    }

    companion object {
        private const val US_IN_MS = 1_000L

        /** Pictures are not sent in the order they are shown: by less than this a track goes back by itself. */
        const val BACK_US = 1_000_000L

        /** A shorter gap is waited out: sound and picture of it may be only late. */
        const val AHEAD_US = 5_000_000L

        /** How far apart the tracks of one stretch may stand. */
        const val NEAR_US = 10_000_000L

        /** Between the last of the old and the first of the new: a picture's time. */
        const val JOINT_US = 40_000L

        /** One track may be behind another by a stretch or two, never by more. */
        private const val KEPT = 4
    }
}
