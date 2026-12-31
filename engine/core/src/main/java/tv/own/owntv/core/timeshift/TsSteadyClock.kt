package tv.own.owntv.core.timeshift

import kotlin.math.abs

/**
 * Makes the clock of a saved MPEG-TS stream go on without a break where the provider's own was thrown back or ahead: at
 * a joint of two recordings, an advertisement put in, a coder started again. A player meeting such a jump stops until
 * the old clock is reached once more, and the place on screen, counted by that clock, is lost with it.
 *
 * Whole packets in, the same packets out: only their times (PCR, PTS, DTS) are written anew, and only past a jump, so an
 * ordinary channel goes through untouched. Between two jumps lies a stretch, all of it moved by the same time, which
 * keeps picture and sound together. Pure: nothing is read or kept but the times.
 */
internal class TsSteadyClock {
    /** [at]: the newest time of the stream's own clock in this stretch; [shift] is added to all of its times. */
    private class Stretch(val shift: Long, var at: Long)

    /** One picture or sound. [isApart]: its times never were near the clock, so they tell nothing of the others'. */
    private class Track(var own: Long, var shift: Long, val isApart: Boolean) {
        fun given() = plus(own, shift)
    }

    private val stretches = ArrayDeque<Stretch>()
    private val tracks = HashMap<Int, Track>()

    /** The stretch the clock is in: a sound may be past the joint already. */
    private var current: Stretch? = null
    private var clockPid = -1
    private var lastOwn = 0L
    private var firstGiven = -1L
    private var step = STEP
    private var sinceClock = 0
    private var holeTo = -1L

    /** Several programmes, each with a clock of its own, are left as they came. */
    private var isMany = false

    /** What follows was saved [ms] after the first packet, for the connection was down or the pieces between are gone. */
    fun hole(ms: Long) {
        holeTo = ms * TICKS_IN_MS
    }

    /** One packet at [p] of [b]. */
    fun packet(b: ByteArray, p: Int) {
        val pid = (b.at(p + 1) and PID_HIGH shl 8) or b.at(p + 2)
        val holds = b.at(p + 3) shr 4 and 3
        val begins = b.at(p + 1) and BEGINS != 0
        val body = p + HEAD + if (holds and HOLDS_FIELD != 0) 1 + b.at(p + HEAD) else 0
        val end = p + TsCutter.PACKET
        if (pid == 0 && begins && holds and HOLDS_BODY != 0) isMany = programmes(b, body, end) > 1
        if (isMany || pid == 0 || pid == NULL_PID) return
        if (pid == clockPid) sinceClock = 0 else sinceClock++
        val hasField = holds and HOLDS_FIELD != 0 && b.at(p + HEAD) >= CLOCK_FIELD
        if (hasField && b.at(p + HEAD + 1) and HAS_CLOCK != 0) clock(b, p + HEAD + 2, pid)
        val isPlain = b.at(p + 3) shr 6 == 0
        if (begins && isPlain && holds and HOLDS_BODY != 0 && body + PES_HEAD <= end) times(b, body, end, pid)
    }

    private fun programmes(b: ByteArray, body: Int, end: Int): Int {
        val table = body + 1 + if (body < end) b.at(body) else return 0
        if (table + TABLE_HEAD > end) return 0
        val last = minOf(table + 3 + (b.at(table + 1) and 0x0F shl 8 or b.at(table + 2)) - CHECK_SUM, end)
        return (table + TABLE_HEAD..last - PROGRAMME step PROGRAMME).count { b.at(it) or b.at(it + 1) != 0 }
    }

    private fun clock(b: ByteArray, at: Int, pid: Int) {
        val time = (b.at(at).toLong() shl 25) or (b.at(at + 1).toLong() shl 17) or (b.at(at + 2).toLong() shl 9) or
            (b.at(at + 3).toLong() shl 1) or (b.at(at + 4).toLong() shr 7)
        val shift = if (clockPid < 0 || pid == clockPid || sinceClock > CLOCK_GONE) {
            clockPid = pid
            sinceClock = 0
            goesOn(time)
        } else {
            near(time).lastOrNull()?.shift ?: return
        }
        if (shift == 0L) return
        val out = plus(time, shift)
        b[at] = (out shr 25).toByte()
        b[at + 1] = (out shr 17).toByte()
        b[at + 2] = (out shr 9).toByte()
        b[at + 3] = (out shr 1).toByte()
        b[at + 4] = ((out and 1L shl 7).toInt() or (b.at(at + 4) and 0x7F)).toByte()
    }

    /** The clock's next [time]: how much it is moved by. */
    private fun goesOn(time: Long): Long {
        pastHole(time)
        val now = current
        val stretch = when {
            now == null -> near(time).lastOrNull() ?: added(stretches.lastOrNull()?.shift ?: 0L, time)
            minus(time, lastOwn) in -BACK..AHEAD -> now.also { if (time > lastOwn) step = minOf(time - lastOwn, STEP_MOST) }
            // A sound or picture that came to the joint before this has begun the stretch already.
            else -> stretches.drop(stretches.indexOf(now) + 1).lastOrNull { abs(minus(time, it.at)) <= NEAR }
                ?: added(minus(plus(plus(lastOwn, now.shift), step), time), time)
        }
        stretch.at = time
        current = stretch
        lastOwn = time
        if (firstGiven < 0) firstGiven = plus(time, stretch.shift)
        return stretch.shift
    }

    /** The first time after a hole says where the stream goes on: as far on as was missed, all of it anew. */
    private fun pastHole(time: Long) {
        if (holeTo < 0) return
        val aim = plus(firstGiven.coerceAtLeast(0L), holeTo)
        holeTo = -1L
        val now = current ?: return
        if (minus(time, lastOwn) >= 0 && abs(minus(plus(time, now.shift), aim)) <= HOLE_SLACK) {
            now.at = time
        } else {
            val next = plus(plus(lastOwn, now.shift), step)
            stretches.clear()
            tracks.clear()
            current = added(minus(if (minus(aim, next) > 0) aim else next, time), time)
        }
        lastOwn = time
    }

    private fun times(b: ByteArray, at: Int, end: Int, pid: Int) {
        val hasMark = b.at(at) == 0 && b.at(at + 1) == 0 && b.at(at + 2) == 1
        if (!hasMark || b.at(at + 3) in UNTIMED || b.at(at + 6) shr 6 != 2) return
        val has = b.at(at + 7) shr 6
        if (has < 2 || at + PES_HEAD + TIME * (has - 1) > end) return
        val shift = shiftOf(pid, time(b, at + PES_HEAD))
        if (shift == 0L) return
        put(b, at + PES_HEAD, plus(time(b, at + PES_HEAD), shift))
        if (has == 3) put(b, at + PES_HEAD + TIME, plus(time(b, at + PES_HEAD + TIME), shift))
    }

    /** By how much a time of stream [pid] is moved: by the stretch it lies in, and where two hold it by the one that lets it go on. */
    private fun shiftOf(pid: Int, time: Long): Long {
        pastHole(time)
        val track = tracks[pid]
        val near = near(time)
        val shift = when {
            near.isEmpty() && track == null -> stretches.lastOrNull()?.shift ?: added(0L, time).shift
            near.isEmpty() && abs(minus(time, track!!.own)) <= NEAR -> track.shift
            near.isEmpty() -> minus(plus(track!!.given(), STEP), time).also { if (!track.isApart) added(it, time) }
            track == null -> near.last().shift
            else -> near.minBy { abs(minus(plus(time, it.shift), track.given())) }
                .takeIf { abs(minus(plus(time, it.shift), track.given())) <= SMOOTH }?.shift ?: near.last().shift
        }
        if (clockPid < 0) stretches.last().at = time
        if (track == null) tracks[pid] = Track(time, shift, isApart = near.isEmpty() && clockPid >= 0)
        track?.own = time
        track?.shift = shift
        return shift
    }

    private fun near(time: Long): List<Stretch> = stretches.filter { abs(minus(time, it.at)) <= NEAR }

    private fun added(shift: Long, at: Long): Stretch {
        val stretch = Stretch(shift, at)
        stretches += stretch
        if (stretches.size > KEPT) stretches.removeFirst()
        return stretch
    }

    private fun ByteArray.at(i: Int): Int = this[i].toInt() and 0xFF

    private fun time(b: ByteArray, at: Int): Long = (b.at(at).toLong() shr 1 and 7L shl 30) or (b.at(at + 1).toLong() shl 22) or
        (b.at(at + 2).toLong() shr 1 shl 15) or (b.at(at + 3).toLong() shl 7) or (b.at(at + 4).toLong() shr 1)

    private fun put(b: ByteArray, at: Int, time: Long) {
        b[at] = (b.at(at) and 0xF1 or ((time shr 30).toInt() and 7 shl 1)).toByte()
        b[at + 1] = (time shr 22).toByte()
        b[at + 2] = ((time shr 15).toInt() shl 1 or 1).toByte()
        b[at + 3] = (time shr 7).toByte()
        b[at + 4] = (time.toInt() shl 1 or 1).toByte()
    }

    private companion object {
        /** The clock has 33 bits and starts over after a day: that is no jump. */
        fun plus(a: Long, b: Long): Long = a + b and CLOCK_MASK

        fun minus(a: Long, b: Long): Long = (a - b + CLOCK_HALF and CLOCK_MASK) - CLOCK_HALF

        const val CLOCK_MASK = (1L shl 33) - 1
        const val CLOCK_HALF = 1L shl 32
        const val TICKS_IN_MS = 90L

        /** A picture's time: what is left between the last before a jump and the first after it, when nothing better is known. */
        const val STEP = 40 * TICKS_IN_MS
        const val STEP_MOST = 200 * TICKS_IN_MS

        /** A shorter step ahead is something lost on the way, and counts as time passed; as in [TsCutter]. */
        const val AHEAD = TsCutter.PCR_JUMP_MS * TICKS_IN_MS

        /** Packets out of their order, not a jump. */
        const val BACK = 1_000 * TICKS_IN_MS

        /** How far the times of picture and sound may be from the clock they go by. */
        const val NEAR = 10_000 * TICKS_IN_MS
        const val SMOOTH = 1_500 * TICKS_IN_MS

        /** The clock counts out a hole by itself when it was not started over: to about this. */
        const val HOLE_SLACK = 3_000 * TICKS_IN_MS

        /** So many packets with none of the clock's stream among them: another stream has the clock now. */
        const val CLOCK_GONE = 100
        const val KEPT = 4

        const val HEAD = 4
        const val PID_HIGH = 0x1F
        const val NULL_PID = 0x1FFF
        const val BEGINS = 0x40
        const val HOLDS_FIELD = 2
        const val HOLDS_BODY = 1
        const val HAS_CLOCK = 0x10
        const val CLOCK_FIELD = 7
        const val PES_HEAD = 9
        const val TIME = 5
        const val TABLE_HEAD = 8
        const val PROGRAMME = 4
        const val CHECK_SUM = 4

        /** Stream numbers whose packets carry no times: maps, padding, private 2, control and directory. */
        val UNTIMED = setOf(0xBC, 0xBE, 0xBF, 0xF0, 0xF1, 0xF2, 0xF8, 0xFF)
    }
}
