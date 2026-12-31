package tv.own.owntv.core.repository

import java.util.Calendar

/**
 * Which programmes keep their description in the database: yesterday, today and tomorrow, as on the LG and
 * Samsung app. Titles are kept for every day of the guide and the archive.
 *
 * The descriptions were four fifths of the guide on disk: a 6 000-channel playlist with its guides took
 * 620 MB, 400 of them text nobody reads a week back or a week ahead. Each sync brings the next day's
 * descriptions, so what is about to be watched always has them.
 */
object EpgDescriptionWindow {
    private const val DAY_MS = 24L * 60 * 60 * 1000

    private fun today(now: Long): Long = Calendar.getInstance().run {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        timeInMillis
    }

    /** The start of yesterday, local time. */
    fun from(now: Long): Long = today(now) - DAY_MS

    /** The end of tomorrow: the guide is synced every day, so the day after gets its text in time. */
    fun to(now: Long): Long = today(now) + 2 * DAY_MS

    fun keeps(startMs: Long, stopMs: Long, now: Long): Boolean = keeps(startMs, stopMs, from(now), to(now))

    /** With the borders worked out before: a calendar for each programme of a guide is hundreds of thousands of them. */
    fun keeps(startMs: Long, stopMs: Long, from: Long, to: Long): Boolean = stopMs > from && startMs < to

    /** [description] if this programme keeps it, otherwise nothing. */
    fun description(description: String?, startMs: Long, stopMs: Long, now: Long): String? =
        description?.takeIf { keeps(startMs, stopMs, now) }
}
