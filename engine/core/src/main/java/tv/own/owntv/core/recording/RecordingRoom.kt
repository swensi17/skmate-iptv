package tv.own.owntv.core.recording

import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus

/** How long the free space lasts, reckoned from what recordings really take. */
object RecordingRoom {

    /** About 5.6 Mbit/s, an ordinary HD channel: used until there is a recording to measure. */
    const val USUAL_BYTES_PER_SECOND = 700_000L

    /** Less than this left is worth saying before a recording begins. */
    const val LOW_SECONDS = 60L * 60

    private const val MEASURE_FROM_SECONDS = 20L
    private const val MEASURED = 10
    private const val MS = 1000L

    /** What one recording takes in a second: the average of the last finished ones. */
    fun usualRate(rows: List<RecordingEntity>): Long {
        val known = rows.filter { it.status == RecordingStatus.COMPLETED }
            .sortedByDescending { it.endedAt ?: 0L }
            .mapNotNull { row -> rateOf(row, row.endedAt ?: return@mapNotNull null) }
            .take(MEASURED)
        return if (known.isEmpty()) USUAL_BYTES_PER_SECOND else known.average().toLong().coerceAtLeast(1L)
    }

    /** What everything being recorded now takes in a second together; with nothing running, what one would. */
    fun rate(rows: List<RecordingEntity>, now: Long): Long {
        val usual = usualRate(rows)
        val running = rows.filter { it.status == RecordingStatus.RECORDING }
        return if (running.isEmpty()) usual else running.sumOf { rateOf(it, now) ?: usual }
    }

    /** Seconds until the reserve is reached, where a recording stops by itself. */
    fun secondsLeft(freeBytes: Long, bytesPerSecond: Long): Long =
        (freeBytes - RecordingRules.RESERVE_BYTES).coerceAtLeast(0L) / bytesPerSecond.coerceAtLeast(1L)

    fun isLow(secondsLeft: Long): Boolean = secondsLeft < LOW_SECONDS

    /** Minutes to show: a guess is not said to the minute. */
    fun roundedMinutes(seconds: Long): Int {
        val minutes = (seconds / 60L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        return when {
            minutes < 10 -> minutes
            minutes < 60 -> minutes / 5 * 5
            else -> minutes / 10 * 10
        }
    }

    private fun rateOf(row: RecordingEntity, until: Long): Long? {
        val seconds = (until - (row.startedAt ?: return null)) / MS
        return if (seconds < MEASURE_FROM_SECONDS || row.bytes <= 0L) null else (row.bytes / seconds).coerceAtLeast(1L)
    }
}
