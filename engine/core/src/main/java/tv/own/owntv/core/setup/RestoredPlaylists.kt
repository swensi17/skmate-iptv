package tv.own.owntv.core.setup

import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.sync.ImportFinalizer
import tv.own.owntv.core.sync.SyncContentTypes
import tv.own.owntv.core.sync.work.CatalogSyncScheduler

/**
 * A restore brings back playlists, not their catalogues, and favourites and history only show once
 * a catalogue is there to relink to. So every playlist with nothing in it yet is fetched now, as an
 * ordinary background sync, instead of an app that stays empty until someone thinks to re-sync.
 * Playlists that already hold content (a restore onto a set-up device) are left alone.
 */
class RestoredPlaylists(
    private val sourceDao: SourceDao,
    private val importFinalizer: ImportFinalizer,
    private val catalogSyncScheduler: CatalogSyncScheduler,
) {
    /** How many playlists are being fetched. */
    suspend fun fetch(): Int {
        val empty = sourceDao.getAllOnce().filter { source ->
            val counts = importFinalizer.contentCounts(source.id)
            counts.channels + counts.movies + counts.series == 0
        }
        empty.forEach { source ->
            catalogSyncScheduler.enqueueSync(
                source.id,
                reason = "restore",
                contentTypes = SyncContentTypes.enabledOf(source),
            )
        }
        return empty.size
    }
}
