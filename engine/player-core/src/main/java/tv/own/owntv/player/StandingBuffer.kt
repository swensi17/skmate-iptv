package tv.own.owntv.player

/**
 * A live channel of the system player whose data arrives while nothing of it can be played: the stream has changed in
 * a way the player does not follow (its clock, its tracks). A slow connection is not that: its buffer grows, if only
 * by little, or too few bytes come. Nor is a server that sends nothing: [BufferingWatch] and the silence limits have it.
 *
 * First the stream is read anew by the same player, which costs a second or two; the channel is opened again only when
 * that did not help. Each time there was no steady picture in between it waits twice as long, up to [BufferingWatch]'s
 * own limit, so that a channel that will not go is not read over and over.
 */
internal class StandingBuffer {
    enum class Verdict { WAIT, READ_ANEW, REOPEN }

    private var standsFrom = 0L
    private var bytesThen = 0L
    private var buffered = 0L
    private var shown = 0
    private var tries = 0

    /** Read anew, and nothing has played since. */
    private var isAnew = false
    private var playsFrom = 0L
    private var bytesPlayed = 0L

    /** Bytes in a second, from the time it played well. */
    private var rate = 0L

    /** Another channel: nothing of the one before is its fault. */
    fun forget() {
        opened()
        tries = 0
        rate = 0L
    }

    /** The same channel opened again: its tries stay counted. */
    fun opened() {
        standsFrom = 0L
        playsFrom = 0L
        isAnew = false
    }

    /** Every look of the watchdog. [loading]: pictures have been shown, and now it waits for more. */
    fun look(now: Long, loading: Boolean, bufferedMs: Long, shown: Int, bytes: Long): Verdict {
        if (!loading) plays(now, bytes) else playsFrom = 0L
        val moved = !loading || standsFrom == 0L || bufferedMs != buffered || shown != this.shown
        buffered = bufferedMs
        this.shown = shown
        if (moved) {
            standsFrom = now
            bytesThen = bytes
            return Verdict.WAIT
        }
        val stood = now - standsFrom
        if (stood < waitMs() || bytes - bytesThen < enough(stood)) return Verdict.WAIT
        val verdict = if (isAnew) Verdict.REOPEN else Verdict.READ_ANEW
        if (!isAnew) tries++
        isAnew = true
        standsFrom = 0L
        return verdict
    }

    private fun plays(now: Long, bytes: Long) {
        isAnew = false
        if (playsFrom == 0L) {
            playsFrom = now
            bytesPlayed = bytes
            return
        }
        val time = now - playsFrom
        if (time >= RATE_AFTER_MS) rate = (bytes - bytesPlayed) * MS_IN_SEC / time
        if (time >= STEADY_MS) tries = 0
    }

    /** A stream read anew may be joined in the middle, and has no picture before its next whole one. */
    private fun waitMs(): Long =
        (FIRST_WAIT_MS shl tries.coerceAtMost(MOST_DOUBLINGS)).coerceIn(if (isAnew) ANEW_WAIT_MS else 0L, BufferingWatch.LIMIT_MS)

    /** Half of what the channel brings in that time when all is well. */
    private fun enough(stoodMs: Long): Long = maxOf(LEAST_BYTES, rate * stoodMs / MS_IN_SEC / 2)

    companion object {
        const val FIRST_WAIT_MS = 3_000L
        const val ANEW_WAIT_MS = 8_000L
        const val STEADY_MS = 20_000L
        private const val RATE_AFTER_MS = 5_000L
        private const val MOST_DOUBLINGS = 4
        private const val LEAST_BYTES = 64 * 1024L
        private const val MS_IN_SEC = 1_000L
    }
}
