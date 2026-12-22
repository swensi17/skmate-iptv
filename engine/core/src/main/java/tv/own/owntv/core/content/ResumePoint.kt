package tv.own.owntv.core.content

import tv.own.owntv.core.database.entity.PlaybackProgressEntity

/** Where a film or an episode counts as watched to its end: the credits are left out. */
private const val WATCHED_FRACTION = 0.95f

/** Whether the title was watched to its end. */
fun PlaybackProgressEntity.isWatchedToEnd(): Boolean =
    durationMs > 0 && positionMs >= (durationMs * WATCHED_FRACTION).toLong()

/**
 * Where a title opens again: the saved position, or the beginning when it was watched to its end. Resuming a
 * finished one showed the credits, and an episode went straight on to the next.
 */
fun PlaybackProgressEntity?.resumePointMs(): Long = if (this == null || isWatchedToEnd()) 0L else positionMs
