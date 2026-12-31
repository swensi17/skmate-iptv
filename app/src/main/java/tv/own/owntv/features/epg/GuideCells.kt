package tv.own.owntv.features.epg

import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/**
 * A row's programmes as they lie on the timeline. Feeds sometimes carry two programmes for the same time: each one
 * begins where the one before it ends, and one hidden completely is left out. Counted once when the row is read, so a
 * step of the timeline asks only for the few on screen and not for two weeks of them.
 */
internal class GuideCells(val programmes: List<EpgProgrammeEntity>, val windowStart: Long, windowEnd: Long) {
    private val from = LongArray(programmes.size)
    private val to = LongArray(programmes.size)
    private val at = IntArray(programmes.size)

    /** How many are to be seen. */
    val size: Int

    init {
        var shownUntil = windowStart
        var n = 0
        programmes.forEachIndexed { i, p ->
            val start = p.startMs.coerceIn(windowStart, windowEnd).coerceAtLeast(shownUntil)
            val stop = p.stopMs.coerceIn(windowStart, windowEnd)
            if (stop > start) {
                from[n] = start
                to[n] = stop
                at[n] = i
                shownUntil = stop
                n++
            }
        }
        size = n
    }

    fun start(cell: Int): Long = from[cell]

    fun stop(cell: Int): Long = to[cell]

    fun programme(cell: Int): EpgProgrammeEntity = programmes[at[cell]]

    /** The first one that ends after [time], [size] when there is none: they follow one another. */
    fun firstEndingAfter(time: Long): Int {
        var low = 0
        var high = size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (to[middle] > time) high = middle else low = middle + 1
        }
        return low
    }

    /** The stretch with nothing on around [time], or null while something is. */
    fun gapAt(time: Long, windowStart: Long, windowEnd: Long): LongRange? {
        if (programmes.any { time in it.startMs until it.stopMs }) return null
        val since = programmes.lastOrNull { it.stopMs <= time }?.stopMs ?: windowStart
        val until = programmes.firstOrNull { it.startMs > time }?.startMs ?: windowEnd
        return since.coerceAtLeast(windowStart)..until.coerceAtMost(windowEnd)
    }
}

/**
 * [old] itself when nothing has changed in it. The screen keeps what it has made for a list for as long as the list is
 * equal, and an equal but new one of 20 000 channels was gone through to its end at every drawing of the screen.
 */
internal fun <T> List<T>.orSame(old: List<T>): List<T> = if (this == old) old else this
