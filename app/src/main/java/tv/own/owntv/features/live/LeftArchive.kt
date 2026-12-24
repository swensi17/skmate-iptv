package tv.own.owntv.features.live

import androidx.compose.runtime.compositionLocalOf
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry

/** The provider's archive the viewer stepped out of: [channel] at the recorded moment [wallMs]. */
internal data class LeftArchive(val channel: ChannelEntity, val wallMs: Long) {
    /** How far behind the present that moment is by [nowMs], in seconds: where the archive opens again. */
    fun backSec(nowMs: Long): Int = ((nowMs - wallMs) / MS_PER_SEC).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
}

/** What an archive shows: the channel, the recorded moment (to the minute) and the programme of that moment. */
data class WatchedArchive(val channelId: Long, val atMs: Long, val programme: XtEpgEntry?)

/** The archive being watched, for the channel lists and programmes drawn over or beside it; null at live. */
internal val LocalWatchedArchive = compositionLocalOf<WatchedArchive?> { null }

/** OK on the programme on air in the player's lists: the channel live, also out of its own archive. */
internal val LocalWatchLive = compositionLocalOf<((ChannelEntity) -> Unit)?> { null }

/**
 * The recorded moment on screen. [watchingMs] is exact once the archive plays, but while a jump is still loading it
 * says the moment before the jump: the one aimed at, [offsetSec] behind the present, counts then. Null at live.
 */
internal fun recordedMoment(offsetSec: Int?, watchingMs: Long?, nowMs: Long): Long? {
    if (offsetSec == null) return watchingMs
    val aimed = nowMs - offsetSec * MS_PER_SEC
    return watchingMs?.takeIf { kotlin.math.abs(it - aimed) <= SAME_PLACE_MS } ?: aimed
}

/**
 * What the player's channel info tells about: the live programme at live; in the archive the programme of the moment
 * watched, or none, never the live one in its place, unless the rewind is still inside it.
 */
internal fun archiveOrLiveGuide(offsetSec: Int?, archive: EpgNowNext?, live: EpgNowNext?, nowMs: Long): EpgNowNext? {
    if (offsetSec == null) return live
    val at = nowMs - offsetSec * MS_PER_SEC
    return archive ?: live?.takeIf { g -> g.now?.let { at in it.startMs until it.stopMs } == true }
}

private const val MS_PER_SEC = 1000L

/** The offset leaves out how far the live picture trails the clock, so the two are never equal to the second. */
private const val SAME_PLACE_MS = 90_000L
