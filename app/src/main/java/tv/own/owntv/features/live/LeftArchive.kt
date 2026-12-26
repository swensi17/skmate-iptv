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

/**
 * Where the archives left for another channel stood: coming back to a channel, however it is reached, goes on from
 * there. A rewind of a minute or two is no place worth a return, and a place left hours ago is not what the viewer
 * comes back for: such a channel plays live.
 */
internal class ArchivePlaces(private val nowMs: () -> Long = System::currentTimeMillis) {
    private class Place(val archive: LeftArchive, val leftMs: Long)

    private val places = LinkedHashMap<Long, Place>()

    fun leave(archive: LeftArchive) {
        val now = nowMs()
        val id = archive.channel.id
        places.remove(id)
        if (now - archive.wallMs >= WORTH_KEEPING_MS) places[id] = Place(archive, now)
        if (places.size > MAX_PLACES) places.remove(places.keys.first())
    }

    /** Where the archive of [channelId] goes on; null when it was not left in one, or too long ago. */
    fun of(channelId: Long): LeftArchive? =
        places[channelId]?.takeIf { nowMs() - it.leftMs <= KEPT_MS }?.archive

    /** The channel went live by the viewer's own choice. */
    fun forget(channelId: Long) {
        places.remove(channelId)
    }

    companion object {
        const val WORTH_KEEPING_MS = 180_000L
        const val KEPT_MS = 6 * 3_600_000L
        private const val MAX_PLACES = 20
    }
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
