package tv.own.owntv.core.epg

import android.content.Context

/** How a file read before is recognised. */
internal interface SeenFile {
    val etag: String
    val lastModified: String
    val sum: String
}

/**
 * A guide file read whole at [readAt]: how to recognise it ([etag], [lastModified], [sum]) and how far it was used.
 * The same file for the same channels holds nothing new until the days move on to what was left out of it.
 */
internal data class GuideSeen(
    /** The address, the channels and days asked for, and the guides standing above this one. */
    val wants: String,
    override val etag: String,
    override val lastModified: String,
    override val sum: String,
    val readAt: Long,
    /** The first programme beyond the days kept, and the first whose text was left out. */
    val programmesUntil: Long,
    val textsUntil: Long,
    /** When finished programmes were last cleared away. */
    val tidiedAt: Long,
) : SeenFile {
    /** Reading the same file again now would store nothing. [aheadMs] is how far the guide is kept. */
    fun isEnough(wants: String?, now: Long, aheadMs: Long, textsTo: Long): Boolean =
        wants == this.wants && now - readAt in 0 until TRUST_MS &&
            now + aheadMs - aheadMs / SLACK <= programmesUntil && textsTo <= textsUntil

    fun needsTidying(now: Long): Boolean = now - tidiedAt !in 0 until TIDY_MS

    fun written(): String =
        listOf(wants, etag, lastModified, sum, readAt, programmesUntil, textsUntil, tidiedAt).joinToString("\n")

    companion object {
        /** Read whole now and then all the same: a server may keep an old mark on a new file. */
        const val TRUST_MS = 3 * 24 * 3_600_000L
        private const val TIDY_MS = 20 * 3_600_000L

        /** The far end may be this part of the days short before the file is read for its sake. */
        private const val SLACK = 5
        private const val FIELDS = 8

        fun read(written: String?): GuideSeen? {
            val f = written?.split('\n')?.takeIf { it.size == FIELDS } ?: return null
            return GuideSeen(
                wants = f[0], etag = f[1], lastModified = f[2], sum = f[3],
                readAt = f[4].toLongOrNull() ?: return null,
                programmesUntil = f[5].toLongOrNull() ?: return null,
                textsUntil = f[6].toLongOrNull() ?: return null,
                tidiedAt = f[7].toLongOrNull() ?: return null,
            )
        }
    }
}

/** What a reading of a guide leaves out at the far end, see [GuideSeen]. */
internal class GuideEdge(private val programmesTo: Long, private val textsTo: Long) {
    var programmesUntil = Long.MAX_VALUE
        private set
    var textsUntil = Long.MAX_VALUE
        private set

    fun see(startMs: Long, hasText: Boolean) {
        if (startMs >= programmesTo && startMs < programmesUntil) programmesUntil = startMs
        if (hasText && startMs >= textsTo && startMs < textsUntil) textsUntil = startMs
    }
}

/** The notes about the guides read, one per guide. */
internal class GuideSeenNotes(context: Context) {
    private val notes = context.getSharedPreferences("guide_seen", Context.MODE_PRIVATE)

    fun of(storeId: Long): GuideSeen? = GuideSeen.read(notes.getString(storeId.toString(), null))

    fun put(storeId: Long, seen: GuideSeen) = notes.edit().putString(storeId.toString(), seen.written()).apply()

    fun forget(storeId: Long) = notes.edit().remove(storeId.toString()).apply()

    /** The feed read last names every channel it has programmes for; not known until a feed was read to its end. */
    fun listsItsChannels(storeId: Long): Boolean = notes.getBoolean(listed(storeId), false)

    fun setListsItsChannels(storeId: Long, all: Boolean) = notes.edit().putBoolean(listed(storeId), all).apply()

    private fun listed(storeId: Long) = "$storeId-listed"
}
