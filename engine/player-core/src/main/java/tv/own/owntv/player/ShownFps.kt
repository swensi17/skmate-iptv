package tv.own.owntv.player

import kotlin.math.abs

/** The frame rates television uses (film, PAL, NTSC and their doubles). */
@Suppress("MagicNumber")
private val STANDARD_FPS = listOf(24, 25, 30, 50, 60)
private const val FPS_SNAP = 0.06f

/**
 * A rate as TVs name it (49.6 is 50, 29.97 is 30): the nearest of the standard ones, or null when it is near none of
 * them. Some decoders count more pictures than are shown, and a wrong "113 fps" is worse than none.
 */
fun standardFps(fps: Float): Int? = STANDARD_FPS.minBy { abs(fps - it) }.takeIf { abs(fps - it) / it < FPS_SNAP }

/**
 * The frame rate of a live channel that does not say its own, from the pictures counted at each look of the watchdog.
 * 24 and 25 are one picture a second apart, and a look a second long is off by as much: the count is taken over
 * [SPAN_MS] and more, and a rate is told only when two looks in a row agree. A burst or a stall starts it again.
 */
internal class ShownFps {
    private var fromAt = 0L
    private var from = 0
    private var lastAt = 0L
    private var last = 0
    private var lastRate = 0f
    private var candidate: Int? = null

    /** What the channel runs at, once known; kept until another rate is as sure. */
    var known: Int? = null
        private set

    fun reset() { restart(0L, 0); lastAt = 0L; last = 0; lastRate = 0f; known = null }

    private fun restart(at: Long, pictures: Int) { fromAt = at; from = pictures; candidate = null }

    fun add(at: Long, pictures: Int) {
        val elapsed = at - lastAt
        val rate = if (lastAt > 0L && elapsed > 0L) (pictures - last) * MS / elapsed else 0f
        val steady = rate > 0f && lastRate > 0f && abs(rate - lastRate) <= lastRate * UNEVEN
        lastAt = at; last = pictures; lastRate = rate
        if (!steady || fromAt == 0L) return restart(at, pictures)
        val span = at - fromAt
        if (span < SPAN_MS) return
        val mean = (pictures - from) * MS / span
        val now = if (abs(mean - BETWEEN) < UNSURE) null else standardFps(mean)
        if (now != null && now == candidate) known = now
        candidate = now
        if (span >= LONGEST_MS) { fromAt = at; from = pictures }
    }

    private companion object {
        const val MS = 1000f
        const val SPAN_MS = 4_000L
        const val LONGEST_MS = 20_000L
        const val UNEVEN = 0.4f
        /** Halfway from 24 to 25: a count this near it tells neither. */
        const val BETWEEN = 24.5f
        const val UNSURE = 0.15f
    }
}
