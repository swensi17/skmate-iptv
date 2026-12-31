package tv.own.owntv.core.sync

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.SeenFile
import tv.own.owntv.core.repository.FeedMarks
import tv.own.owntv.core.repository.FetchedGuide
import tv.own.owntv.core.repository.GuideFetch
import tv.own.owntv.core.repository.programmeKey

/** A playlist file read to its end at [readAt], and what came of it. */
internal data class PlaylistSeen(
    /** The playlist's own settings and the app's version: with others the same file gives other rows. */
    val settings: Long,
    /** How many rows it left. Another number now means somebody else has been at them. */
    val rows: Int,
    override val etag: String,
    override val lastModified: String,
    override val sum: String,
    val readAt: Long,
) : SeenFile {
    fun isEnough(settings: Long, rows: Int, now: Long): Boolean =
        settings == this.settings && rows == this.rows && rows > 0 && now - readAt in 0 until TRUST_MS

    fun written(): String = listOf(settings, rows, etag, lastModified, sum, readAt).joinToString("\n")

    companion object {
        /** Read whole now and then all the same: a server may keep an old mark on a new file. */
        const val TRUST_MS = 3 * 24 * 3_600_000L
        private const val FIELDS = 6

        fun read(written: String?): PlaylistSeen? {
            val f = written?.split('\n')?.takeIf { it.size == FIELDS } ?: return null
            return PlaylistSeen(
                settings = f[0].toLongOrNull() ?: return null,
                rows = f[1].toIntOrNull() ?: return null,
                etag = f[2], lastModified = f[3], sum = f[4],
                readAt = f[5].toLongOrNull() ?: return null,
            )
        }

        /** What the provider told about itself changes by its own and is no part of how a file is read. */
        fun settingsOf(source: SourceEntity): Long = programmeKey(
            source.copy(lastSyncAt = null, maxConnections = 0, maxConnectionsProbedAt = 0, serverTimeZone = null).toString(),
            CoreBuildInfo.versionCode.toLong(),
        )
    }
}

/** Where the notes are kept; null for a playlist not read yet. */
internal interface PlaylistNotes {
    fun of(sourceId: Long): String?
    fun put(sourceId: Long, note: String?)
}

internal class StoredPlaylistNotes(context: Context) : PlaylistNotes {
    private val notes by lazy { context.getSharedPreferences("playlist_seen", Context.MODE_PRIVATE) }

    override fun of(sourceId: Long): String? = notes.getString(sourceId.toString(), null)

    override fun put(sourceId: Long, note: String?) = notes.edit().putString(sourceId.toString(), note).apply()
}

/**
 * Tells an automatic refresh whether the playlist's file is the one read last time. Twenty thousand channels taken
 * apart and compared row by row once a day, to find that nothing changed, was work for nothing.
 */
internal class PlaylistFile(
    private val fetch: GuideFetch,
    private val notes: PlaylistNotes,
    private val folder: File,
    /** How many rows of the playlist are stored. */
    private val rows: suspend (sourceId: Long) -> Int,
) {
    private fun file(source: SourceEntity) = File(folder, "playlist-${source.id}.tmp")

    /** Null when the stored rows are what the file says; else the file, to be given to [read]. */
    suspend fun changed(source: SourceEntity, url: String, headers: Map<String, String>, attempts: Int, now: Long): FetchedGuide.Fresh? {
        val seen = PlaylistSeen.read(notes.of(source.id))
            ?.takeIf { it.isEnough(PlaylistSeen.settingsOf(source), rows(source.id), now) }
        val to = file(source)
        val fetched = fetch.download(url, source.userAgent, attempts, seen, to, headers)
        if (fetched is FetchedGuide.Fresh) {
            // Half a playlist would only have its rows written for the next one to write again.
            fetched.broke?.let {
                to.delete()
                throw it
            }
            return fetched
        }
        to.delete()
        return null
    }

    suspend fun <T> read(source: SourceEntity, take: suspend (InputStream) -> T): T {
        val from = file(source)
        try {
            return GZIPInputStream(from.inputStream(), UNPACK).use { take(it) }
        } finally {
            from.delete()
        }
    }

    /** Before rows are written: broken off half way, they are no longer what the note says. */
    fun forget(sourceId: Long) = notes.put(sourceId, null)

    /** After all rows are written. [source] as it is stored now, with the guide address the file brought. */
    suspend fun note(source: SourceEntity, marks: FeedMarks, now: Long) {
        val sum = marks.sum ?: return
        val seen = PlaylistSeen(
            PlaylistSeen.settingsOf(source), rows(source.id), marks.etag, marks.lastModified, sum, now,
        )
        notes.put(source.id, seen.written())
    }

    private companion object {
        const val UNPACK = 32 * 1024
    }
}
