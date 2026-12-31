package tv.own.owntv.core.epg

import android.util.Log
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.live.LiveEpgReader
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/**
 * Takes the guides a playlist brought off the list together with it. Four of them stayed after every deleted
 * playlist and went on being downloaded each day.
 */
class PlaylistGuides(
    private val sourceDao: SourceDao,
    private val store: EpgSourceStore,
    private val epgRepository: EpgRepository,
    private val scheduler: EpgSyncScheduler,
    private val reader: LiveEpgReader,
    private val defaults: () -> GuideDefaults,
) {
    /** Once [gone] is no longer among the playlists. Its guides are not marked as removed: added again, it brings them back. */
    suspend fun release(gone: SourceEntity) {
        val table = defaults()
        val listed = store.getAll()
        val left = sourceDao.observeAll().first().filter { it.id != gone.id }.flatMap { broughtBy(it, table) }
        val free = (GuideDefaults.toRelease(listed, broughtBy(gone, table), left) + listed.filter { it.playlist == gone.id })
            .distinctBy { it.id }
        if (free.isEmpty()) return
        free.forEach {
            scheduler.cancelSync(it.id)
            epgRepository.clear(it.id)
            store.release(it.id)
        }
        Log.i(TAG, "sourceId=${gone.id} deleted with ${free.size} guides")
        // The guides under them did not keep what they already held; now they answer for its channels.
        val first = listed.indexOf(free.first())
        listed.drop(first).filterNot { it in free }.forEach { scheduler.enqueueSync(it.id, "source_removed") }
        reader.onGuidesChanged()
    }

    companion object {
        private const val TAG = "PlaylistGuides"

        /** The guides [source] itself brings to the list; the shared ones belong to no playlist. */
        internal fun broughtBy(source: SourceEntity, table: GuideDefaults): List<DefaultGuide> {
            val portal = source.type == SourceType.STALKER
            val named = table.forPlaylist(source.name, source.url.takeIf { !portal }, ownGuides(source))
                .filterNot { GuideKey.of(it.url) in table.sharedKeys }
            return if (portal) named + DefaultGuide(source.name, EpgRepository.stalkerGuideUrl(source.id)) else named
        }

        /** The playlist's `url-tvg`, or the Xtream panel's own guide (the address XtreamClient.xmltvUrl gives). */
        internal fun ownGuides(s: SourceEntity): String? = when {
            !s.epgUrl.isNullOrBlank() -> AccountLink.fill(s.epgUrl, s.username, s.password)
            s.type == SourceType.XTREAM -> {
                val u = java.net.URLEncoder.encode(s.username.orEmpty(), "UTF-8")
                val p = java.net.URLEncoder.encode(s.password.orEmpty(), "UTF-8")
                "${s.url.trimEnd('/')}/xmltv.php?username=$u&password=$p"
            }
            else -> null
        }
    }
}
