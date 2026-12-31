package tv.own.owntv.core.sync

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.BulkInsertHelper
import androidx.room.execSQL
import androidx.room.useWriterConnection
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.live.workDispatcher

/** Per-type counts after a playlist import, for the success breakdown. */
data class SyncCounts(val channels: Int, val movies: Int, val series: Int, val epg: Int = 0)

/**
 * Runs after a playlist syncs: returns the per-type content counts for the success message, and attaches
 * the playlist's guides ([attachGuides]).
 *
 * SkMate attaches guides by itself (OwnTV left it to the user, which meant typing the guide address for
 * every provider): the playlist's own `url-tvg` / Xtream `xmltv.php`, else its provider's guide from
 * `assets/epg/guides.json`, then the shared guides that fill the rest and bring channel logos. A guide
 * added here is downloaded at once and refreshed daily; the user can still remove or reorder it in
 * Settings → EPG sources, and a removed one is not added back ([EpgSourceStore.dismissed]).
 */
class ImportFinalizer(
    private val channelDao: ChannelDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val db: OwnTVDatabase,
    private val bulkInsertHelper: BulkInsertHelper,
    private val metadataDao: tv.own.owntv.core.database.dao.MetadataDao,
    private val epgSourceStore: tv.own.owntv.core.epg.EpgSourceStore,
    private val settings: tv.own.owntv.core.settings.SettingsRepository,
    private val epgSyncScheduler: tv.own.owntv.core.sync.work.EpgSyncScheduler,
    private val guideDefaults: () -> tv.own.owntv.core.epg.GuideDefaults,
) {
    suspend fun finalize(staleSource: SourceEntity, deferIndexes: Boolean = false): SyncCounts {
        // The sync has just written what the playlist declared (its `url-tvg` guide, a portal's feed) into
        // the row; the caller's copy predates it. Read it back, or the playlist's own guide is never added.
        val source = runCatching { db.sourceDao().getById(staleSource.id) }.getOrNull() ?: staleSource
        val counts = contentCounts(source.id)
        registerPortalGuide(source)
        attachGuides(source)
        // Bounded TTL eviction of the TMDB caches — they grow without limit as the user
        // browses. Piggy-backed here (the operation that changes data), never on cold start.
        // Indexed DELETE on updatedAt; evicted rows simply re-fetch on next focus.
        runCatching {
            val cutoff = System.currentTimeMillis() - METADATA_TTL_MS
            val cache = metadataDao.evictCacheOlderThan(cutoff)
            val matches = metadataDao.evictMatchesOlderThan(cutoff)
            if (cache > 0 || matches > 0) Log.i(TAG, "Metadata eviction: cache=$cache matches=$matches")
        }
        if (!deferIndexes) {
            // A sync does REPLACE on 100k+ rows, which invalidates SQLite's planner statistics
            // (sqlite_stat1). With stale stats the query planner IGNORES the single-column and
            // composite indices on channels/movies/series and falls back to a full table scan +
            // temp B-tree sort — the Movies/Series grids' 2–3s cold-open. ANALYZE refreshes the
            // stats so the existing indices get used again, dropping the open back to <300ms. Same
            // trick EPG uses after its bulk sync (EpgRepository.refreshUrl). Safe, idempotent,
            // <1s even on 100k rows.
            ensureContentIndexes()
        }
        return counts
    }

    /**
     * A Stalker portal that publishes no XMLTV feed still HAS a guide — its own — and until now there
     * was no way to reach it, so those users saw an empty Guide and no catch-up list while the same
     * portal worked in other players. Put it on the Settings → EPG Sources list once the portal has synced, so
     * it is there to be pressed.
     *
     * Deliberately register-only. Nothing is downloaded here: EPG has been user-initiated since
     * v2.2.0, and an automatic guide crawl after every catalog sync is exactly what that decision
     * ruled out. A portal that advertises an XMLTV feed keeps using it (it is the better guide, with
     * real channel names) — this is only for the portals that offer nothing else.
     */
    private suspend fun registerPortalGuide(source: SourceEntity) {
        if (source.type != tv.own.owntv.core.model.SourceType.STALKER) return
        if (!source.epgUrl.isNullOrBlank()) return
        // The user can switch a portal's own guide off per playlist; respect it, and do not put the
        // entry back on the list every time the catalog syncs.
        if (!source.importPortalEpg) return
        runCatching {
            val url = tv.own.owntv.core.repository.EpgRepository.stalkerGuideUrl(source.id)
            // Removed from the list by the user: it comes back only when they add it themselves.
            if (url in epgSourceStore.dismissed()) return
            epgSourceStore.ensure(
                source.name,
                url,
                source.userAgent,
            )
        }.onFailure { Log.w(TAG, "Unable to register the portal guide for sourceId=${source.id}", it) }
    }

    /**
     * Adds the playlist's guides to the EPG list (no repeats), downloads the new ones now and sets them
     * to refresh every 24 hours. A Stalker portal keeps its own path ([registerPortalGuide]) for its
     * first guide; the shared guides still apply to it.
     */
    suspend fun attachGuides(source: SourceEntity) {
        if (source.type == tv.own.owntv.core.model.SourceType.XTREAM && waitsForPassword(source)) return
        runCatching {
            if (!waitsForPassword(source)) giveAccount(source)
            val isStalker = source.type == tv.own.owntv.core.model.SourceType.STALKER
            val own = tv.own.owntv.core.epg.PlaylistGuides.ownGuides(source)
            val wanted = guideDefaults().forPlaylist(source.name, if (isStalker) null else source.url, own)
                .filterNot { isStalker && it.name == source.name }
            val known = epgSourceStore.getAll().map { it.url }
            for (guide in tv.own.owntv.core.epg.GuideDefaults.toAttach(wanted, known, epgSourceStore.dismissed())) {
                val added = epgSourceStore.add(guide.name, guide.url, source.userAgent.takeIf { guide.name == source.name })
                // On the list, but downloaded only if the others leave many channels empty (SpareGuide).
                if (guide.spare) continue
                settings.setEpgAutoRefresh(added.id, tv.own.owntv.core.settings.EpgRefresh(tv.own.owntv.core.settings.EpgAutoRefresh.HOURS_24))
                if (guide.logos) settings.setEpgUseLogos(added.id, true)
                epgSyncScheduler.enqueueSync(added.id, reason = "auto_guide", policy = androidx.work.ExistingWorkPolicy.KEEP)
                Log.i(TAG, "attached guide '${guide.name}' to sourceId=${source.id}")
            }
        }.onFailure { Log.w(TAG, "Unable to attach guides for sourceId=${source.id}", it) }
    }

    /** From a backup without a password and not synced since: an address made now would have no password in it. */
    private fun waitsForPassword(source: SourceEntity): Boolean =
        source.password.isNullOrBlank() && source.lastSyncAt == null

    /** The guides that waited for this playlist's account ([tv.own.owntv.core.epg.WaitingGuide]) get it and are downloaded. */
    private suspend fun giveAccount(source: SourceEntity) {
        epgSourceStore.giveAccount(source.id, source.username, source.password).forEach { guide ->
            epgSyncScheduler.enqueueSync(guide, reason = "auto_guide", policy = androidx.work.ExistingWorkPolicy.REPLACE)
        }
    }

    /** Current content counts for a source (no EPG) — for the success message and the Playlists list rows. */
    suspend fun contentCounts(sourceId: Long): SyncCounts = SyncCounts(
        channels = channelDao.countForSourceOnce(sourceId),
        movies = movieDao.countForSourceOnce(sourceId),
        series = seriesDao.countForSourceOnce(sourceId),
    )

    /**
     * Ensure the Movies/Series/Channels grid read-indices exist and the planner statistics are fresh.
     * Fresh imports may drop the non-unique content indices to speed up bulk inserts, so this rebuilds the
     * single-column and composite read paths, then refreshes `sqlite_stat1` with ANALYZE so SQLite keeps
     * choosing them instead of reverting to a full-table sort. Mirrors `EpgRepository.ensureEpgIndexes`.
     * Called inline for normal re-syncs and from the deferred background worker for first-ever imports.
     */
    suspend fun ensureContentIndexes() = withContext(workDispatcher(Dispatchers.IO)) {
        val startedAt = SystemClock.elapsedRealtime()
        Log.i(TAG, "ensureContentIndexes start")
        runCatching {
            val indexesStartedAt = SystemClock.elapsedRealtime()
            // Idempotent (IF NOT EXISTS): no-op once the indices exist. Covers DBs that somehow lack
            // them. Canonical list shared with BulkInsertHelper's restore and the migration heal, so
            // this pass can never miss an index those paths expect (the old hand-copied list omitted
            // the rating-sort indexes — drift that crashed the next migration's schema validation).
            db.useWriterConnection { connection ->
                listOf("channels", "movies", "series").forEach { table ->
                    OwnTVDatabase.EXPECTED_NON_UNIQUE_INDEXES.getValue(table).forEach { connection.execSQL(it) }
                }
            }
            Log.d(TAG, "ensureContentIndexes create indexes ms=${SystemClock.elapsedRealtime() - indexesStartedAt}")

            // Refresh planner stats so the indices above are chosen for the grids' "WHERE … ORDER BY …" —
            // without this, stale stats from a bulk REPLACE make SQLite ignore them and full-sort.
            val analyzeStartedAt = SystemClock.elapsedRealtime()
            bulkInsertHelper.analyzeTables("movies", "series", "channels", "categories")
            Log.d(TAG, "ensureContentIndexes analyze ms=${SystemClock.elapsedRealtime() - analyzeStartedAt}")
        }.onSuccess {
            Log.i(TAG, "ensureContentIndexes end ms=${SystemClock.elapsedRealtime() - startedAt}")
        }.onFailure {
            Log.w(TAG, "ensureContentIndexes failed ms=${SystemClock.elapsedRealtime() - startedAt}", it)
        }
    }

    companion object {
        private const val TAG = "ImportFinalizer"

        /** TMDB cache TTL: entries untouched for this long are evicted after a sync.
         *  90 days ≫ the repository's own refresh window, so this only drops long-abandoned rows. */
        private const val METADATA_TTL_MS = 90L * 24 * 60 * 60 * 1000
    }
}
