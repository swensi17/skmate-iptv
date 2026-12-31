package tv.own.owntv.core.repository

import android.os.SystemClock
import android.util.Log
import androidx.room.execSQL
import androidx.room.immediateTransaction
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.CorePerf
import tv.own.owntv.core.database.BulkInsertHelper
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.database.entity.EpgChannelEntity
import tv.own.owntv.core.epg.EpgMatcher
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.entity.programmeContentHash
import tv.own.owntv.core.database.entity.withDetails
import tv.own.owntv.core.epg.FeedDedupe
import tv.own.owntv.core.epg.GuideEdge
import tv.own.owntv.core.epg.GuideSeen
import tv.own.owntv.core.epg.GuideSeenNotes
import tv.own.owntv.core.live.isGivingWay
import tv.own.owntv.core.live.workDispatcher
import tv.own.owntv.core.live.yieldToViewer
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.parser.XmltvFeed
import tv.own.owntv.core.parser.XmltvParser
import tv.own.owntv.core.parser.XmltvWanted
import tv.own.owntv.core.parser.XtreamClient

/**
 * Fetches and stores the bulk XMLTV guide for a source (Xtream `xmltv.php`, or a M3U playlist's
 * `url-tvg`). Only programmes overlapping a rolling window are kept, and finished rows are pruned, so
 * the guide stays bounded. The grid reads from [EpgDao]; per-channel now/next still uses Xtream's
 * short-EPG separately.
 */
class EpgRepository(
    private val epgDao: EpgDao,
    private val http: HttpClient,
    private val xtream: XtreamClient,
    private val channelDao: ChannelDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    private val context: android.content.Context,
    private val db: tv.own.owntv.core.database.OwnTVDatabase,
    private val bulkInsertHelper: BulkInsertHelper,
    private val sourceDao: tv.own.owntv.core.database.dao.SourceDao,
    private val stalkerEpg: tv.own.owntv.core.stalker.StalkerEpgLoader,
    private val epgSources: tv.own.owntv.core.epg.EpgSourceStore,
    private val viewerFirst: tv.own.owntv.core.live.ViewerFirst,
) {

    /** Where a source's downloaded XMLTV is cached, so a later smart-match can top up programmes from it
     *  without re-hitting the network (see [storeProgrammesForIdsFromCache]). */
    private fun cacheFile(storeId: Long) = java.io.File(context.cacheDir, "epg_$storeId$EPG_CACHE_SUFFIX")

    /**
     * Where the download is tee'd *while it runs*. It only becomes [cacheFile] once the parse has
     * completed cleanly, so a guide truncated by a network drop is never left behind under the name
     * readers trust. The `.tmp` suffix also keeps it out of [storeProgrammesForIdsFromCache]'s
     * `endsWith(".xmltv")` scan while it's being written.
     */
    private fun tempCacheFile(storeId: Long) = java.io.File(context.cacheDir, "epg_$storeId$EPG_CACHE_TEMP_SUFFIX")

    /**
     * Drop temp caches abandoned by a killed process. Only files older than the cache TTL are touched:
     * a *fresh* `.tmp` may belong to another source syncing right now, and deleting it would silently
     * cost that sync its cache.
     */
    private fun sweepOrphanedTempCaches(now: Long) {
        runCatching {
            context.cacheDir.listFiles()
                ?.forEach {
                    val expired = epgCacheStoreId(it.name) != null && now - it.lastModified() >= CACHE_TTL_MS
                    if (expired || isOrphanedEpgTempCache(it.name, it.lastModified(), now, CACHE_TTL_MS) || isOldPlainEpgCache(it.name)) it.delete()
                }
        }
    }

    /**
     * Ensure every non-unique `epg_programmes` index exists — the Guide read-index
     * `(sourceId, epgChannelId)` turns the "which channels have guide data" lookup from a
     * multi-second full scan into a fast index scan; the others are Room-declared and get dropped
     * by an eligible fresh EPG bulk import, so this pass must recreate ALL of them (the canonical
     * list is shared with BulkInsertHelper's restore and the migration heal — a missing index would
     * crash the next migration's schema validation). Indexes are **permanent** and
     * **auto-maintained** by SQLite, so this builds them exactly once (in the background) and is an
     * instant no-op every call after. Run at startup (for users who already have EPG) and after
     * each EPG sync (for brand-new EPG).
     */
    suspend fun ensureEpgIndexes() = withContext(workDispatcher(Dispatchers.IO)) {
        try {
            val startedAt = SystemClock.elapsedRealtime()
            db.useWriterConnection { connection ->
                tv.own.owntv.core.database.OwnTVDatabase.EXPECTED_NON_UNIQUE_INDEXES
                    .getValue("epg_programmes")
                    .forEach { connection.execSQL(it) }
            }
            Log.d("EpgRepository", "ensureEpgIndexes ms=${SystemClock.elapsedRealtime() - startedAt}")
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w("EpgRepository", "Unable to create EPG guide index", e)
        }
    }

    /**
     * How far forward the guide is stored, from the user's "Guide days to keep".
     *
     * Read per sync rather than cached, so changing the setting takes effect on the next refresh
     * without an app restart. One value feeds the sync window and the prune, so the two can never
     * disagree about what should be on disk.
     */
    private suspend fun guideAheadMs(): Long =
        settings.guideDaysToKeep.first().toLong() * 24 * 60 * 60 * 1000


    /**
     * The set of normalised EPG ids the user's channels actually reference: every channel's tvg-id plus
     * any persisted smart-match overrides. Public XMLTV feeds carry thousands of channels the user doesn't
     * have, so the bulk sync filters programmes to this set instead of storing the whole feed. Returns null
     * when we can't determine any ids (no channels / no tvg-ids) — caller then stores everything (never
     * filter the guide down to empty).
     */
    private suspend fun neededEpgIds(): Set<String>? {
        val ids = HashSet<String>()
        try {
            channelDao.allEpgChannelIds().forEach { ids.add(it) } // already lower+trim from SQL
        } catch (c: CancellationException) {
            throw c
        } catch (e: NoProgrammesInWindowException) {
            throw e
        } catch (e: Exception) {
            Log.w("EpgRepository", "Unable to read channel EPG ids — using unfiltered guide sync", e)
        }
        try {
            // EVERY profile's matches, not just the one that happens to be signed in. The sync filters
            // the feed down to this set, so reading only the active profile silently dropped every
            // other profile's hand-matched channels out of the download — their guide then emptied on
            // the next sync, and switching profile was the only way to notice.
            for (profile in db.profileDao().getAllOnce()) {
                customize.observe(profile.id, MediaType.LIVE).first().epgMatches.values
                    .forEach { ids.add(it.trim().lowercase()) }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w("EpgRepository", "Unable to read custom EPG matches — using unfiltered guide sync", e)
        }
        return ids.ifEmpty { null }
    }

    /**
     * The guide ids whose **past** is worth keeping: every catch-up channel's own id, plus whatever a
     * hand-made match points it at.
     *
     * The match half is the part that is easy to get wrong and expensive to get wrong. A matched
     * catch-up channel reads its guide under a *different* id from its own `epgChannelId`, so a prune
     * that consulted only the column would delete exactly the history that channel needs, and the
     * user would find their archive empty on the channels they had bothered to fix by hand. Every
     * profile's matches are consulted, for the same reason [neededEpgIds] consults them all.
     *
     * Resolved through [tv.own.owntv.core.customize.EpgMatchResolver], not the raw map, so a match
     * made before a playlist was deleted and re-added still protects its history.
     */
    private suspend fun catchupGuideIds(): Map<String, Int>? {
        val ids = HashMap<String, Int>()
        fun keep(id: String?, days: Int) {
            val key = id?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return
            // A channel that does not say how long its archive is keeps the whole window.
            val d = if (days > 0) days else Int.MAX_VALUE
            ids[key] = maxOf(ids[key] ?: 0, d)
        }
        val catchupChannels = runCatching { channelDao.allCatchupChannels() }.getOrElse {
            Log.w("EpgRepository", "Unable to read catch-up channels — keeping all history this run", it)
            return null
        }
        if (catchupChannels.isEmpty()) return emptyMap()
        catchupChannels.forEach { ch -> keep(ch.epgChannelId, ch.catchupDays) }
        try {
            for (profile in db.profileDao().getAllOnce()) {
                val resolver = customize.observe(profile.id, MediaType.LIVE).first().epgMatchResolver
                catchupChannels.forEach { ch -> keep(resolver.epgIdFor(ch), ch.catchupDays) }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            // A hand-matched catch-up channel reads its guide under an id that is NOT its own column,
            // so without the matches this set is incomplete — and pruning against an incomplete set
            // deletes exactly the archive the user bothered to fix by hand. Decline to prune instead.
            Log.w("EpgRepository", "Unable to read EPG matches — keeping all history this run", e)
            return null
        }
        return ids
    }

    /**
     * Drop finished programmes, keeping a full archive **only for channels that can replay it**.
     *
     * Seven days of history used to be kept for every channel. On a 7,083-channel lineup where a few
     * hundred have catch-up, that is overwhelmingly history nobody can watch — and it is not free: it
     * inflates every scan, every DISTINCT, the ANALYZE, the backup, and the prune itself, which was
     * measured at 38.9 s of a 112 s sync on the maintainer's television.
     *
     * Everything else keeps [RECENT_PAST_MS], which is what the player overlay's "Before" slot and a
     * just-finished programme need, and nothing more.
     *
     * The keep-set goes into a temporary table rather than an `IN (...)` list: it can run to thousands
     * of ids, and SQLite rejects a statement with more than 999 bound parameters on older Android.
     */
    private suspend fun pruneFinishedProgrammes(now: Long, storeId: Long) = withContext(workDispatcher(Dispatchers.IO)) {
        val archiveCutoff = now - WINDOW_BACK_MS
        val recentCutoff = now - RECENT_PAST_MS
        // Anything beyond the horizon the user asked for is dropped as well, so lowering "Guide days
        // to keep" actually frees the space rather than leaving orphaned rows the sync stops touching.
        runCatching { epgDao.pruneFuture(now + guideAheadMs()) }
            .onFailure { Log.w("EpgRepository", "Unable to prune beyond the guide horizon", it) }
        // Beyond the archive window nothing is replayable, whatever the channel is.
        epgDao.prune(archiveCutoff)
        // One copy of a programme two guides both carry, and it stays with the one that answers for the channel:
        // dropped from that one, its schedule had holes, because a lower guide never fills them.
        runCatching { dropCopies(storeId) }.onFailure { Log.w("EpgRepository", "Unable to drop copied programmes", it) }
        // Out of the description window a programme keeps its title only: most of the guide's size was text.
        runCatching { epgDao.dropDescriptionsOutside(EpgDescriptionWindow.from(now), EpgDescriptionWindow.to(now)) }
            .onFailure { Log.w("EpgRepository", "Unable to drop old descriptions", it) }

        val keep = catchupGuideIds()
        if (keep == null) {
            // Could not work out which channels can replay their past. Deleting on a guess would take
            // archives that cannot be re-downloaded, so this run keeps everything inside the archive
            // window and tries again on the next sync. Costs disk; cannot cost data.
            CorePerf.log { "epg_retention skipped=unknown-catchup archiveH=${WINDOW_BACK_MS / 3_600_000}" }
            return@withContext
        }
        if (keep.isEmpty()) {
            // No catch-up anywhere: nothing can replay anything, so keep only the recent past.
            epgDao.prune(recentCutoff)
            CorePerf.log { "epg_retention catchupIds=0 recentPastH=${RECENT_PAST_MS / 3_600_000}" }
            return@withContext
        }
        db.useWriterConnection { connection ->
            connection.execSQL("DROP TABLE IF EXISTS `epg_keep_history`")
            connection.execSQL(
                "CREATE TEMP TABLE `epg_keep_history` (`epgChannelId` TEXT PRIMARY KEY NOT NULL, `cutoff` INTEGER NOT NULL)",
            )
            connection.execSQL("DELETE FROM `epg_keep_history`")
            // Room's own transaction helper rather than hand-written BEGIN/COMMIT: this runs on a
            // pooled connection that Room may already have in a transaction, and immediateTransaction
            // handles the nesting.
            connection.immediateTransaction {
                usePrepared("INSERT OR IGNORE INTO `epg_keep_history` VALUES (?, ?)") { statement ->
                    keep.forEach { (id, days) ->
                        statement.clearBindings()
                        statement.bindText(1, id)
                        statement.bindLong(2, archiveCutoff(now, days))
                        statement.step()
                        statement.reset()
                    }
                }
            }
            connection.usePrepared(
                // A catch-up channel keeps its history only as far back as its own archive goes.
                "DELETE FROM `epg_programmes` WHERE `stopMs` < ? AND NOT EXISTS (SELECT 1 FROM `epg_keep_history` k " +
                    "WHERE k.`epgChannelId` = `epg_programmes`.`epgChannelId` AND k.`cutoff` <= `epg_programmes`.`stopMs`)",
            ) { statement ->
                statement.bindLong(1, recentCutoff)
                statement.step()
            }
            connection.execSQL("DROP TABLE IF EXISTS `epg_keep_history`")
        }
        CorePerf.log { "epg_retention catchupIds=${keep.size} recentPastH=${RECENT_PAST_MS / 3_600_000} archiveH=${WINDOW_BACK_MS / 3_600_000}" }
    }

    /** Leaves each programme with the highest guide that carries it, for every pair [storeId] is part of. */
    private suspend fun dropCopies(storeId: Long) {
        val priority = epgSources.priority()
        storedGuides().filter { it != storeId }.forEach { other ->
            if (priority.isAbove(other, storeId)) {
                epgDao.deleteCopies(higher = other, lower = storeId)
            } else {
                epgDao.deleteCopies(higher = storeId, lower = other)
            }
        }
    }

    /** The guides with programmes stored, one index step each. */
    private suspend fun storedGuides(): List<Long> {
        val ids = ArrayList<Long>()
        var id = epgDao.nextStoredGuide(Long.MIN_VALUE)
        while (id != null) {
            ids += id
            id = epgDao.nextStoredGuide(id)
        }
        return ids
    }

    /** How far back a catch-up channel's history is kept: its own archive days and half a day, never past the window. */
    private fun archiveCutoff(now: Long, days: Int): Long =
        if (days == Int.MAX_VALUE) now - WINDOW_BACK_MS else maxOf(now - WINDOW_BACK_MS, now - days * DAY_MS - ARCHIVE_MARGIN_MS)

    /**
     * Per guide id, the earliest stop time a sync accepts — [pruneFinishedProgrammes]' rule, applied
     * before writing instead of after. Unknown catch-up set: the whole window, as retention does.
     */
    private fun pastCutoff(now: Long, archiveFrom: Long, keep: Map<String, Int>?): (String) -> Long {
        if (keep == null) return { archiveFrom }
        val recent = now - RECENT_PAST_MS
        return { key -> keep[key]?.let { maxOf(archiveFrom, archiveCutoff(now, it)) } ?: recent }
    }

    /** The guide URL for a source, or null if it has no EPG feed. A manual EPG URL always wins. */
    fun guideUrl(source: SourceEntity): String? = when (source.type) {
        SourceType.XTREAM -> source.epgUrl?.takeIf { it.isNotBlank() } ?: xtream.xmltvUrl(source)
        SourceType.M3U -> source.epgUrl?.takeIf { it.isNotBlank() }
        SourceType.LOCAL_BACKUP -> null
        // Stalker: user-pasted XMLTV, or the portal-advertised one adopted into epgUrl at sync
        // (StalkerSyncer.adoptPortalXmltvUrl) — and failing both, the portal's OWN
        // guide, addressed by the marker URL below — unless the user has switched that off for this
        // playlist. A portal that offers no XMLTV is the common case, and it used to mean no guide and
        // no catch-up at all.
        SourceType.STALKER -> source.epgUrl?.takeIf { it.isNotBlank() }
            ?: stalkerGuideUrl(source.id).takeIf { source.importPortalEpg }
    }

    /**
     * Every guide feed a source offers. An M3U header may advertise several XMLTV feeds in one
     * comma-separated `url-tvg` (a provider covering two countries, say), and the whole string used to
     * be stored — and requested — as one address, which can only 404. Splitting here rather than at
     * import means playlists that already stored a joined value are fixed without a migration.
     */
    fun guideUrls(source: SourceEntity): List<String> = splitGuideUrls(guideUrl(source))

    /**
     * Refresh one playlist source's guide (used by the one-time migration). Returns programmes written.
     * Only the first feed of a comma-separated header is synced *here*: everything stored under one id
     * is one feed's worth of guide, and a second download would prune the first one's programmes as
     * stale. The further feeds are registered as EPG sources of their own, each with its own id, and
     * refreshed through [refreshUrl] like any other feed.
     */
    suspend fun refresh(source: SourceEntity, onProgress: (channels: Int, programmes: Int) -> Unit = { _, _ -> }): Int {
        val url = guideUrls(source).firstOrNull() ?: return 0
        return refreshUrl(source.id, url, source.userAgent, onProgress = onProgress)
    }

    /**
     * Download [url] (XMLTV, gzip-aware) into the guide tables keyed by [storeId], keeping only the
     * rolling window. Used for standalone EPG sources (negative ids). Throws on network/parse failure.
     */
    suspend fun refreshUrl(
        storeId: Long,
        url: String,
        userAgent: String?,
        /** Nobody asked for it now: a guide known to have none of the channels is not downloaded again ([GuideRest]). */
        automatic: Boolean = false,
        onProgress: (channels: Int, programmes: Int) -> Unit = { _, _ -> },
    ): Int {
        val askedAt = SystemClock.elapsedRealtime()
        // Asked for by hand, it does not wait out the pauses of an automatic one that came first.
        if (automatic) refreshLock.lock() else viewerFirst.asked { refreshLock.lock() }
        try {
            return refreshUrlLocked(storeId, url, userAgent, askedAt, automatic, onProgress)
        } finally {
            refreshLock.unlock()
        }
    }

    /**
     * One guide at a time. Each sync holds a batch of programmes with their descriptions and the parser's
     * buffers; three sources syncing together after a first playlist ran a 192 MB heap out. The database
     * takes one writer anyway, so in turn costs almost nothing in total time.
     */
    private val refreshLock = kotlinx.coroutines.sync.Mutex()

    private val unchanged = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    /** The last refresh of this guide brought the file already stored, so there is nothing to do after it either. */
    fun cameUnchanged(storeId: Long): Boolean = storeId in unchanged

    private val seen by lazy { GuideSeenNotes(context) }
    private val fetch = GuideFetch(http)

    private val rest by lazy { tv.own.owntv.core.epg.GuideRest(context) }

    /** The last whole download: it is also the answer to whoever asked for the same guide while it ran. */
    @Volatile private var finished: FinishedDownload? = null

    private suspend fun refreshUrlLocked(
        storeId: Long,
        url: String,
        userAgent: String?,
        askedAt: Long,
        automatic: Boolean,
        onProgress: (channels: Int, programmes: Int) -> Unit,
    ): Int = withContext(workDispatcher(Dispatchers.IO)) {
        // A portal guide is not a download, so it cannot go through the XMLTV path below — but it is
        // stored, pruned, matched and read exactly like one, which is why it is addressed as a URL
        // and lives in the same EPG-source list with the same "sync now" button and error line.
        stalkerSourceIdOf(url)?.let { portalSourceId ->
            return@withContext refreshFromPortal(storeId, portalSourceId, onProgress)
        }
        val now = System.currentTimeMillis()
        val startedAt = SystemClock.elapsedRealtime()
        unchanged.remove(storeId)
        val from = now - WINDOW_BACK_MS
        val aheadMs = guideAheadMs()
        val to = now + aheadMs
        val globallyEmpty = bulkInsertHelper.tableIsEmpty("epg_programmes")
        val sourceEmpty = !epgDao.hasProgrammes(storeId)
        val freshSource = sourceEmpty

        // Filter programmes to the channels the user actually has (tvg-ids + persisted matches). Public
        // feeds carry far more channels than the user owns, so this is the single biggest sync speedup —
        // ~10–20× fewer rows. We still store ALL <channel> entries (cheap, needed as smart-match candidates).
        // Null = couldn't determine any ids → don't filter (never reduce the guide to empty).
        val needed = neededEpgIds()
        if (automatic && needed != null && rest.isResting(storeId, url, needed, now)) throw GuideMatchesNoChannelException()
        // Adding a playlist asks for its guide twice, the screen and the background job: the second waited for the first
        // and then read the whole feed again to write nothing.
        val wanted = guideWants(needed, aheadMs)
        finished?.takeIf { it.answers(storeId, url, wanted, askedAt) }?.let {
            Log.i("EpgRepository", "EPG sync joined sourceId=$storeId written=${it.written}")
            return@withContext it.written
        }
        val catchup = catchupGuideIds()
        val wants = catchup?.let { keep -> guidesAbove(storeId)?.let { "${url.hashCode()}|$wanted|${keep.hashCode()}|$it" } }
        val known = seen.of(storeId)?.takeIf { it.isEnough(wants, now, aheadMs, EpgDescriptionWindow.to(now)) }
        // Nobody waits for an automatic refresh, so its file is downloaded whole first; anything else is read as it comes.
        val fetched = if (automatic && !sourceEmpty) {
            fetch.download(url, userAgent, EPG_DOWNLOAD_ATTEMPTS, known, tempCacheFile(storeId))
        } else {
            null
        }
        if (known != null && fetched is FetchedGuide.Same) {
            keepStored(storeId, known, fetched.marks, now)
            unchanged.add(storeId)
            Log.i("EpgRepository", "EPG file unchanged sourceId=$storeId ms=${SystemClock.elapsedRealtime() - startedAt}")
            return@withContext 0
        }
        val marks = fetched?.marks ?: FeedMarks()
        seen.forget(storeId)
        Log.d("EpgRepository", "EPG channel filter sourceId=$storeId ids=${needed?.size ?: 0} active=${needed != null}")
        // In the background a portion is short: the database is not held long, and the remote is asked after more often.
        val chunkSize = when {
            isGivingWay() -> CHUNK_BACKGROUND
            freshSource -> BulkInsertHelper.CHUNK_FRESH
            else -> BulkInsertHelper.CHUNK
        }
        val channels = LinkedHashMap<String, EpgChannelEntity>()
        val channelsWithProgrammes = HashSet<String>()
        val buffer = ArrayList<EpgProgrammeEntity>(chunkSize)
        // Rows whose text or details changed and whose times did not: written without touching an index.
        val rewritten = ArrayList<EpgProgrammeEntity>()
        // Per-channel, lazily-loaded and capped hash tracker: huge guides (millions of programme rows)
        // must never be mirrored into one giant in-memory map on a low-RAM TV box. Channels beyond the
        // cap degrade to write-through (REPLACE on the natural-key unique index keeps that correct).
        val hashTracker = ProgrammeHashTracker(epgDao, storeId, freshSource, MAX_TRACKED_PROGRAMMES)
        // The same programme a guide above this one already holds is not stored twice: four guides on one
        // playlist kept a quarter of their rows as copies the screens then hid.
        val elsewhere = if (globallyEmpty) null else higherGuidesKeys(storeId)
        val preloadStartedAt = SystemClock.elapsedRealtime()
        hashTracker.preload(db)
        Log.d("EpgRepository", "EPG hash preload sourceId=$storeId ms=${SystemClock.elapsedRealtime() - preloadStartedAt}")
        var processedCount = 0
        var writtenCount = 0
        var inserted = 0
        var updated = 0
        var skipped = 0
        var parseCompleted = false
        var feed: XmltvFeed? = null
        var removedProgrammes = 0
        var removedChannels = 0
        // Timing trace: the download/parse and the DB writes are interleaved, so "write" is summed as
        // it happens and "parse" is what is left of the wall clock once it is taken out.
        var writeMs = 0L
        var pruneMs = 0L

        // Stream the feed: parse it as it downloads (no waiting for the whole file) while ALSO teeing the raw
        // bytes into a local cache file. The retained file lets a later smart-match top up just that channel's
        // programmes without another network round-trip — without slowing the live sync. The first
        // replacement batch is committed atomically so readers keep seeing the old guide until the new rows
        // are ready.
        // …tee'd to a temp name and promoted only on a clean parse: a truncated file would otherwise be
        // indistinguishable from a complete one for a full day, and a smart-match reading it would
        // conclude the missing channels simply have no schedule.
        val file = cacheFile(storeId)
        val tmpFile = tempCacheFile(storeId)
        sweepOrphanedTempCaches(now)
        suspend fun storeBuffered() {
            val rows = buffer.size + rewritten.size
            if (rows == 0) return
            val startedAt = SystemClock.elapsedRealtime()
            writeProgrammes(buffer, rewritten)
            writtenCount += rows
            buffer.clear()
            rewritten.clear()
            writeMs += SystemClock.elapsedRealtime() - startedAt
        }
        // One per sync: drops a feed's second copy of a programme before it is written (FeedDedupe).
        val feedDedupe = FeedDedupe()
        // The past is accepted only where retention would keep it: the recent past everywhere, the
        // whole archive window for catch-up channels. Accepting a week of history for every channel
        // and deleting it after the sync meant re-inserting all of it on every sync.
        val pastCutoffFor = pastCutoff(now, from, catchup)
        val textsFrom = EpgDescriptionWindow.from(now)
        val textsTo = EpgDescriptionWindow.to(now)
        val edge = GuideEdge(programmesTo = to, textsTo = textsTo)
        try {
            bulkInsertHelper.withOptimizedBulkInsert(
                "epg_programmes",
                ftsTable = null,
                eligible = globallyEmpty,
                ftsOnly = false,
            ) {
                val parse: suspend (java.io.InputStream) -> Unit = { source ->
                    feed = XmltvParser.parse(
                        source,
                        onChannel = { id, name, icon ->
                            // Ids are stored normalized (trim+lowercase) so guide lookups can use the
                            // (epgChannelId, startMs) index directly — XMLTV ids often differ from the
                            // panel's epg_channel_id only in case.
                            val key = id.trim().lowercase()
                            channels.getOrPut(key) {
                                // Normalized here, once per sync, instead of on every keystroke
                                // of the "Match EPG" search and every auto-match run.
                                EpgChannelEntity(
                                    sourceId = storeId,
                                    epgChannelId = key,
                                    displayName = name,
                                    iconUrl = icon,
                                    normName = name?.let(EpgMatcher::normalizeForEpg),
                                    normId = EpgMatcher.normalizeForEpg(key),
                                )
                            }
                        },
                        wanted = { key, startMs, stopMs ->
                            when {
                                startMs >= to -> {
                                    // Not read further, so taken to have a text: at worst the file is read a day early.
                                    edge.see(startMs, hasText = true)
                                    XmltvWanted.NOTHING
                                }
                                stopMs <= pastCutoffFor(key) -> XmltvWanted.NOTHING
                                elsewhere?.contains(programmeKey(key, startMs)) == true -> {
                                    edge.see(startMs, hasText = true)
                                    XmltvWanted.NOTHING
                                }
                                startMs >= textsTo -> XmltvWanted.TITLE
                                else -> XmltvWanted.ALL
                            }
                        },
                        onProgramme = { programme ->
                            val key = programme.channelKey
                            val startMs = programme.startMs
                            val stopMs = programme.stopMs
                            edge.see(startMs, hasText = programme.hasText)
                            if (feedDedupe.accept(key, startMs, stopMs, programme.title)) {
                                channelsWithProgrammes.add(key)
                                val description = programme.description?.takeIf { stopMs > textsFrom }
                                val hash = programmeContentHash(programme.title, description, stopMs, programme.details)
                                // The retention takes yesterday's texts off the rows without touching their hash:
                                // such a row still is what the feed says, and writing it again changes nothing.
                                val earlier = programme.description?.takeIf { description == null }?.let {
                                    programmeContentHash(programme.title, it, stopMs, programme.details)
                                } ?: hash
                                fun row(id: Long) = EpgProgrammeEntity(
                                    id = id,
                                    sourceId = storeId,
                                    epgChannelId = key,
                                    startMs = startMs,
                                    stopMs = stopMs,
                                    title = programme.title,
                                    description = description,
                                    contentHash = hash,
                                ).withDetails(programme.details)
                                when (val decision = hashTracker.observe(key, startMs, stopMs, hash, earlier)) {
                                    ProgrammeDecision.New -> {
                                        buffer.add(row(id = 0))
                                        inserted++
                                    }
                                    is ProgrammeDecision.Changed -> {
                                        (if (decision.sameTimes) rewritten else buffer).add(row(decision.id))
                                        updated++
                                    }
                                    ProgrammeDecision.Unchanged -> skipped++
                                    // Over the memory cap (or duplicate-in-feed fallback): write through —
                                    // the unique (sourceId, epgChannelId, startMs) index + REPLACE dedupe.
                                    ProgrammeDecision.WriteThrough -> {
                                        buffer.add(row(id = 0))
                                        inserted++
                                    }
                                }
                                processedCount++
                                if (buffer.size + rewritten.size >= chunkSize) {
                                    storeBuffered()
                                    onProgress(channelsWithProgrammes.size, processedCount)
                                } else if (processedCount == 1 || processedCount % PROGRESS_PROGRAMME_STEP == 0) {
                                    onProgress(channelsWithProgrammes.size, processedCount)
                                }
                            }
                        },
                        channelFilter = needed,
                        onPortion = ::yieldToViewer,
                    )
                }
                if (fetched is FetchedGuide.Fresh) {
                    tmpFile.inputStream().buffered().use { parse(it) }
                    // Half a file ends like a whole one here, and what it lacks must not be deleted.
                    fetched.broke?.let { throw it }
                } else {
                    parseWhileDownloading(url, userAgent, tmpFile, marks, parse)
                }
                // A login page or an empty answer is not a guide: the stored one stays.
                if (channels.isEmpty() && processedCount == 0) throw NotAGuideException()
                storeBuffered()
                if (channels.isNotEmpty()) {
                    val channelsStartedAt = SystemClock.elapsedRealtime()
                    epgDao.upsertChannels(channels.values.toList())
                    val channelsMs = SystemClock.elapsedRealtime() - channelsStartedAt
                    writeMs += channelsMs
                    Log.d(
                        "EpgRepository",
                        "EPG channels store sourceId=$storeId rows=${channels.size} ms=$channelsMs",
                    )
                }
                parseCompleted = true
                feed?.let { seen.setListsItsChannels(storeId, it.listsItsChannels) }
            }
            if (parseCompleted && channels.isNotEmpty() && processedCount == 0) {
                // Filtered to the playlists' channels and none of the feed's is one of them: the guide
                // has programmes, just for channels no playlist links to yet.
                if (needed != null && channels.keys.none { it in needed }) {
                    rest.hasNone(storeId, url, needed, now)
                    throw GuideMatchesNoChannelException()
                }
                throw NoProgrammesInWindowException()
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: NoProgrammesInWindowException) {
            throw e
        } catch (e: Exception) {
            // Network drop or an unrecoverable parse position. Keep whatever we already pulled — a partial
            // guide beats none — and only fail outright if we got nothing at all.
            if (writtenCount == 0 && buffer.isEmpty() && rewritten.isEmpty() && channels.isEmpty()) throw e
            storeBuffered()
            if (channels.isNotEmpty()) {
                val channelsStartedAt = SystemClock.elapsedRealtime()
                epgDao.upsertChannels(channels.values.toList())
                val channelsMs = SystemClock.elapsedRealtime() - channelsStartedAt
                writeMs += channelsMs
                Log.d(
                    "EpgRepository",
                    "EPG channels store sourceId=$storeId rows=${channels.size} ms=$channelsMs",
                )
            }
            Log.w("EpgRepository", "EPG sync incomplete — keeping partial (written=$writtenCount accepted=$processedCount inserted=$inserted updated=$updated skipped=$skipped)", e)
        } finally {
            // The rows already written stay (a partial guide still beats none) — only the *cache file*
            // is held to a completeness bar, because unlike the rows it gets re-read later as if it were
            // the whole feed. Anything short of a clean parse leaves the previous good cache in place.
            if (parseCompleted && tmpFile.length() > 0) {
                if (!(file.delete() || !file.exists()) || !tmpFile.renameTo(file)) {
                    Log.w("EpgRepository", "EPG cache promote failed storeId=$storeId — cache skipped this run")
                }
            }
            if (tmpFile.exists()) tmpFile.delete() // no-op after a successful rename
        }
        // Everything above is download + parse + the writes interleaved with it; everything below is
        // retention. Splitting the wall clock here is what makes parseMs and pruneMs mean something.
        val parsedAt = SystemClock.elapsedRealtime()
        yieldToViewer()
        if (parseCompleted) {
            removedProgrammes = pruneRemovedProgrammes(storeId, hashTracker)
            removedChannels = pruneRemovedChannels(storeId, channels.keys + channelsWithProgrammes)
        }
        val pruneStartedAt = SystemClock.elapsedRealtime()
        pruneFinishedProgrammes(now, storeId)
        Log.d("EpgRepository", "EPG prune sourceId=$storeId ms=${SystemClock.elapsedRealtime() - pruneStartedAt}")
        // No collapse after the sync any more. Deleting one feed's copy of a programme another feed also
        // carries made it "missing" to that feed's next sync, which wrote it again — every row, every
        // sync. Copies inside one feed are now dropped while reading (FeedDedupe); copies across feeds
        // are left for EpgDedupe, which hides them on read as it always has.
        pruneMs = SystemClock.elapsedRealtime() - parsedAt
        compactIfBloated()
        ensureEpgIndexes() // new/refreshed EPG → make sure the Guide read-index exists (no-op if already there)
        val analyzeStartedAt = SystemClock.elapsedRealtime()
        runCatching { bulkInsertHelper.analyzeTables("epg_programmes", "epg_channels") }
            .onSuccess {
                Log.d("EpgRepository", "EPG analyze sourceId=$storeId ms=${SystemClock.elapsedRealtime() - analyzeStartedAt}")
            }
            .onFailure { Log.w("EpgRepository", "Unable to analyze EPG tables", it) }
        trimLog()
        if (parseCompleted) finished = FinishedDownload(storeId, url, wanted, SystemClock.elapsedRealtime(), writtenCount)
        marks.sum?.takeIf { parseCompleted && wants != null }?.let { sum ->
            seen.put(
                storeId,
                GuideSeen(wants.orEmpty(), marks.etag, marks.lastModified, sum, now, edge.programmesUntil, edge.textsUntil, now),
            )
        }
        onProgress(channelsWithProgrammes.size, processedCount)
        Log.i(
            "EpgRepository",
            "EPG incremental sync sourceId=$storeId inserted=$inserted updated=$updated skipped=$skipped removedProgrammes=$removedProgrammes removedChannels=$removedChannels " +
                "accepted=$processedCount written=$writtenCount ms=${SystemClock.elapsedRealtime() - startedAt}",
        )
        CorePerf.log {
            val totalMs = SystemClock.elapsedRealtime() - startedAt
            "epg_sync sourceId=$storeId fresh=$freshSource filteredIds=${needed?.size ?: -1} " +
                "channelsIn=${channels.size} accepted=$processedCount written=$writtenCount " +
                "inserted=$inserted updated=$updated skipped=$skipped " +
                "removedProgrammes=$removedProgrammes removedChannels=$removedChannels " +
                "windowBackH=${WINDOW_BACK_MS / 3_600_000} windowAheadH=${aheadMs / 3_600_000} " +
                "parseMs=${parsedAt - startedAt - writeMs} writeMs=$writeMs pruneMs=$pruneMs " +
                "analyzeMs=${totalMs - (parsedAt - startedAt) - pruneMs} totalMs=$totalMs"
        }
        writtenCount
    }

    /** The feed parsed as it arrives and copied to [cache] on the way. */
    private suspend fun parseWhileDownloading(
        url: String,
        userAgent: String?,
        cache: java.io.File,
        marks: FeedMarks,
        parse: suspend (java.io.InputStream) -> Unit,
    ) {
        GzipCacheStream(cache.outputStream()).use { out ->
            http.get(url, userAgent, maxAttempts = EPG_DOWNLOAD_ATTEMPTS, onHeaders = marks::read) { input ->
                val summed = SummedStream(input)
                val copied = TeeInputStream(summed, out)
                parse(copied)
                marks.sum = runCatching { copied.drain(); summed.sum() }.getOrNull()
            }
        }
    }

    /** The file is the one read last time: the stored guide stays, and only finished programmes go once a day. */
    private suspend fun keepStored(storeId: Long, known: GuideSeen, marks: FeedMarks, now: Long) {
        val downloaded = tempCacheFile(storeId)
        if (!downloaded.exists()) {
            confirmEpgCache(cacheFile(storeId), now)
        } else if (!downloaded.renameTo(cacheFile(storeId).also { it.delete() })) {
            downloaded.delete()
        }
        val tidy = known.needsTidying(now)
        if (tidy) pruneFinishedProgrammes(now, storeId)
        seen.put(
            storeId,
            known.copy(
                etag = marks.etag.ifEmpty { known.etag },
                lastModified = marks.lastModified.ifEmpty { known.lastModified },
                tidiedAt = if (tidy) now else known.tidiedAt,
            ),
        )
    }

    /**
     * The files of the guides above [storeId]: what they hold is not stored for it, so other files there mean this
     * one is read again. Null when that cannot be told (a portal's guide is no file).
     */
    private suspend fun guidesAbove(storeId: Long): String? {
        val priority = epgSources.priority()
        val above = StringBuilder()
        for (id in storedGuides()) {
            if (id == storeId || !priority.isAbove(id, storeId)) continue
            val note = seen.of(id) ?: return null
            above.append(id).append(':').append(note.sum).append(':').append(note.wants.hashCode()).append(',')
        }
        return above.toString()
    }

    /**
     * Crawl a Stalker portal's own guide into the tables keyed by [storeId] (bulk `get_epg_info`
     * is still never used). Written in batches as it parses, so the payload is never
     * held; rows are keyed by the portal's channel id, which is what `StalkerSyncer` gives a portal
     * channel that has no XMLTV id of its own.
     *
     * A failed crawl throws with the guide left as it was. A crawl that returns nothing throws
     * [NoProgrammesInWindowException], the same answer the XMLTV path gives for a feed that carries
     * no programmes we can use — the apps already explain that one.
     */
    private suspend fun refreshFromPortal(
        storeId: Long,
        portalSourceId: Long,
        onProgress: (channels: Int, programmes: Int) -> Unit,
    ): Int {
        val startedAt = SystemClock.elapsedRealtime()
        val source = sourceDao.getById(portalSourceId)
            ?: throw PortalGuideSourceGoneException(portalSourceId)
        val now = System.currentTimeMillis()
        val from = now - WINDOW_BACK_MS
        val to = now + guideAheadMs()
        var written = 0
        val channels = LinkedHashSet<String>()
        val crawled = CrawledProgrammes()
        // The portal keys its guide by its OWN channel id, but a channel that came with an `xmltv_id`
        // is stored under that instead — so the two disagree on exactly the channels most likely to
        // have a guide. Translate every row into the key its channel is actually stored under; a
        // portal id with no channel of its own keeps the portal id, which is what the fallback in
        // StalkerSyncer gives those channels anyway.
        val guideKeys = channelDao.guideKeysForSource(portalSourceId)
            .associate { it.remoteId.trim().lowercase() to it.epgChannelId.trim().lowercase() }
        val channelIds = channelDao.remoteIdsForSource(portalSourceId)
        val outcome = stalkerEpg.crawl(
            source = source,
            from = from,
            to = to,
            cacheDir = context.cacheDir,
            channelIds = channelIds,
            // Straight through to the EPG screen, so a portal guide counts up like any other feed
            // instead of sitting on "Connecting…" until it finishes.
            onProgress = { seenChannels, programmes -> onProgress(seenChannels, programmes) },
        ) { batch ->
            writeProgrammes(
                batch.map {
                    EpgProgrammeEntity(
                        sourceId = storeId,
                        epgChannelId = guideKeys[it.epgChannelId] ?: it.epgChannelId,
                        startMs = it.startMs,
                        stopMs = it.stopMs,
                        title = it.title,
                        description = EpgDescriptionWindow.description(it.description, it.startMs, it.stopMs, now),
                    )
                },
                rewritten = emptyList(),
            )
            written += batch.size
            batch.forEach {
                val key = guideKeys[it.epgChannelId] ?: it.epgChannelId
                channels.add(key)
                crawled.add(key, it.startMs)
            }
        }
        if (outcome.programmes == 0) throw NoProgrammesInWindowException()
        // A guide channel row per channel we saw, so the EPG matcher and the "guide channels" counts
        // treat a portal guide like any other. The portal's EPG payload carries no display name, so
        // the id doubles as the label — the matcher keys on the id regardless.
        epgDao.upsertChannels(
            channels.map {
                EpgChannelEntity(
                    sourceId = storeId,
                    epgChannelId = it,
                    displayName = it,
                    iconUrl = null,
                    normName = EpgMatcher.normalizeForEpg(it),
                    normId = EpgMatcher.normalizeForEpg(it),
                )
            },
        )
        // Programmes this crawl did not replace and the window no longer covers. The portal is the
        // whole truth for this store, so anything outside the window it just served is stale.
        epgDao.pruneOutsideWindow(storeId, from, to)
        dropMoved(storeId, crawled)
        pruneFinishedProgrammes(now, storeId)
        ensureEpgIndexes()
        runCatching { bulkInsertHelper.analyzeTables("epg_programmes", "epg_channels") }
            .onFailure { Log.w("EpgRepository", "Unable to analyze EPG tables", it) }
        onProgress(channels.size, written)
        Log.i(
            "EpgRepository",
            "EPG portal sync storeId=$storeId portalSourceId=$portalSourceId method=${outcome.method} " +
                "period=${outcome.periodDays} channels=${channels.size} written=$written " +
                "ms=${SystemClock.elapsedRealtime() - startedAt}",
        )
        return written
    }

    /** A programme the portal moved: its old start is inside what the crawl just brought, and not among it. */
    private suspend fun dropMoved(storeId: Long, crawled: CrawledProgrammes) {
        val gone = db.useReaderConnection { connection ->
            connection.usePrepared("SELECT id, epgChannelId, startMs FROM epg_programmes WHERE sourceId = ?") { statement ->
                statement.bindLong(1, storeId)
                val ids = ArrayList<Long>()
                while (statement.step()) {
                    if (crawled.replaces(statement.getText(1), statement.getLong(2))) ids += statement.getLong(0)
                }
                ids
            }
        }
        gone.chunked(QUERY_CHUNK).forEach { epgDao.deleteProgrammesByIds(it) }
    }

    /**
     * The address answered with something that is not a guide: a login page, an empty body. Worth another try,
     * and the stored guide stays. The message is a stable comparison key, as below.
     */
    class NotAGuideException : java.io.IOException("Not a guide: no channel START_TAG in the answer")

    /**
     * The feed downloaded and parsed in full, and carried no programme for the days we keep.
     *
     * A definitive answer, not a failure: the server did everything right, so repeating the request
     * produces the same nothing. See [tv.own.owntv.core.sync.work.shouldRetryEpgSync].
     *
     * The message is a stable English comparison key, not user-facing wording — it is stored per
     * source and classified for display by [tv.own.owntv.core.util.classifySyncFailure]. It used to
     * have none at all, which left the EPG screen with nothing to show and the row reading "Not
     * synced yet" as though the sync had never run.
     */
    open class NoProgrammesInWindowException(
        message: String = "Guide has no programmes in the guide window",
    ) : java.io.IOException(message)

    /**
     * The feed carried channels, but not one of them is a channel the playlists use (by tvg-id or a
     * saved match), so the sync kept none of its programmes. Not an empty guide: Auto-match pairs the
     * channels by name, and the next sync keeps theirs. Still definitive, like its parent — syncing
     * again unchanged gives the same answer. The message is a stable comparison key, as above.
     */
    class GuideMatchesNoChannelException :
        NoProgrammesInWindowException("Guide channels match no playlist channel")

    /**
     * A portal guide whose playlist has since been deleted. Definitive for the same reason — the
     * row it points at is gone, and waiting does not bring it back.
     */
    class PortalGuideSourceGoneException(portalSourceId: Long) :
        java.io.IOException("Portal guide source $portalSourceId no longer exists")

    /**
     * Writes [batch] in one plain transaction through one statement, rather than the DAO's insert inside
     * [tv.own.owntv.core.database.transaction]: that nests Room's own transaction as a SAVEPOINT, and the
     * bundled SQLite then re-walks the savepoint's whole in-memory journal after every row — 7 ms a row on
     * a TV for a 10,000-row batch, against microseconds without it. Same SQL as the generated insert.
     */
    private suspend fun writeProgrammes(batch: List<EpgProgrammeEntity>, rewritten: List<EpgProgrammeEntity>) {
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                if (rewritten.isNotEmpty()) {
                    usePrepared(REWRITE_PROGRAMME_SQL) { statement ->
                        for (p in rewritten) {
                            statement.bindText(1, p.title)
                            p.description?.let { statement.bindText(2, it) } ?: statement.bindNull(2)
                            statement.bindLong(3, p.contentHash.toLong())
                            p.categories?.let { statement.bindText(4, it) } ?: statement.bindNull(4)
                            p.year?.let { statement.bindLong(5, it.toLong()) } ?: statement.bindNull(5)
                            p.rating?.let { statement.bindText(6, it) } ?: statement.bindNull(6)
                            p.lengthMin?.let { statement.bindLong(7, it.toLong()) } ?: statement.bindNull(7)
                            p.episode?.let { statement.bindText(8, it) } ?: statement.bindNull(8)
                            statement.bindLong(9, p.id)
                            statement.step()
                            statement.reset()
                        }
                    }
                }
                if (batch.isEmpty()) return@immediateTransaction
                usePrepared(UPSERT_PROGRAMME_SQL) { statement ->
                    for (p in batch) {
                        statement.bindLong(1, p.id)
                        statement.bindLong(2, p.sourceId)
                        statement.bindText(3, p.epgChannelId)
                        statement.bindLong(4, p.startMs)
                        statement.bindLong(5, p.stopMs)
                        statement.bindText(6, p.title)
                        p.description?.let { statement.bindText(7, it) } ?: statement.bindNull(7)
                        statement.bindLong(8, p.contentHash.toLong())
                        p.categories?.let { statement.bindText(9, it) } ?: statement.bindNull(9)
                        p.year?.let { statement.bindLong(10, it.toLong()) } ?: statement.bindNull(10)
                        p.rating?.let { statement.bindText(11, it) } ?: statement.bindNull(11)
                        p.lengthMin?.let { statement.bindLong(12, it.toLong()) } ?: statement.bindNull(12)
                        p.episode?.let { statement.bindText(13, it) } ?: statement.bindNull(13)
                        statement.step()
                        statement.reset()
                    }
                }
            }
        }
    }

    private suspend fun pruneRemovedProgrammes(sourceId: Long, tracker: ProgrammeHashTracker): Int {
        val startedAt = SystemClock.elapsedRealtime()
        val staleIds = tracker.staleTrackedIds()
        staleIds.chunked(QUERY_CHUNK).forEach { epgDao.deleteProgrammesByIds(it) }
        Log.d("EpgRepository", "EPG programme prune sourceId=$sourceId stale=${staleIds.size} overflowed=${tracker.overflowed} ms=${SystemClock.elapsedRealtime() - startedAt}")
        return staleIds.size
    }

    private suspend fun pruneRemovedChannels(sourceId: Long, seenChannelIds: Set<String>): Int {
        val startedAt = SystemClock.elapsedRealtime()
        val existingChannelIds = epgDao.epgChannelIdsForSource(sourceId)
        val staleIds = if (seenChannelIds.isEmpty()) {
            if (existingChannelIds.isNotEmpty()) {
                epgDao.clearChannelsForSource(sourceId)
                epgDao.clearSource(sourceId)
            }
            existingChannelIds
        } else {
            existingChannelIds.filterNot(seenChannelIds::contains).also { stale ->
                stale.chunked(QUERY_CHUNK).forEach {
                    epgDao.deleteChannelsByEpgIds(sourceId, it)
                    // The per-channel hash tracker never loads channels absent from the feed, so
                    // their leftover programmes must be dropped here rather than by the id prune.
                    epgDao.deleteProgrammesForChannels(sourceId, it)
                }
            }
        }
        Log.d("EpgRepository", "EPG channel prune sourceId=$sourceId stale=${staleIds.size} ms=${SystemClock.elapsedRealtime() - startedAt}")
        return staleIds.size
    }

    /**
     * Top up programmes for newly-matched [epgIds] from the **cached** XMLTV file(s) — no network. Used right
     * after a smart-match so the channels' guide fills in instantly (the bulk sync filters to the channels you
     * have, so a freshly-matched id wasn't stored). Parses each cache file ONCE for the whole id set. Returns
     * false if there's no fresh (≤24h) cache to read — the caller then does a full network re-sync.
     *
     * [givesWay]: stops for the viewer between portions, when an automatic refresh asks and holds nothing up.
     */
    suspend fun storeProgrammesForIdsFromCache(epgIds: Set<String>, givesWay: Boolean = false): Boolean = withContext(workDispatcher(Dispatchers.IO)) {
        val keys = epgIds.map { it.trim().lowercase() }.filterTo(HashSet()) { it.isNotBlank() }
        if (keys.isEmpty()) return@withContext true
        val now = System.currentTimeMillis()
        val from = now - WINDOW_BACK_MS; val to = now + guideAheadMs()
        val pastCutoffFor = pastCutoff(now, from, catchupGuideIds())
        // Only promoted (complete) caches are eligible — an in-flight or abandoned `.xmltv.tmp` is
        // excluded by name, so a truncated download can't be mistaken for the whole feed.
        val files = context.cacheDir.listFiles()
            ?.filter { isUsableEpgCache(it.name, it.length(), it.lastModified(), now, CACHE_TTL_MS) }
            ?: emptyList<java.io.File>()
        if (files.isEmpty()) return@withContext false // no fresh cache → caller falls back to a network re-sync
        Log.d("EpgRepository", "Cached EPG channel filter ids=${keys.size} files=${files.size}")

        val storeFiles = files.mapNotNull { f ->
            epgCacheStoreId(f.name)?.let { it to f }
        }
        val storeIds = storeFiles.map { it.first }
        // Written as it is read, a few thousand at a time: holding every matched channel's programmes (with
        // their descriptions) until the end ran a 192 MB heap out on a large playlist. A channel's old rows are
        // cleared once, before its first write, so later batches only add to it.
        val textsFrom = EpgDescriptionWindow.from(now)
        val textsTo = EpgDescriptionWindow.to(now)
        val collected = HashMap<String, MutableList<EpgProgrammeEntity>>()
        val cleared = HashSet<String>()
        var pending = 0
        var insertedTotal = 0
        suspend fun flush() {
            for ((key, rows) in collected) {
                if (rows.isEmpty()) continue
                if (cleared.add(key)) epgDao.clearChannelForSources(key, storeIds)
                rows.chunked(QUERY_CHUNK).forEach { epgDao.upsertProgrammes(it) }
                insertedTotal += rows.size
            }
            collected.clear()
            pending = 0
        }
        for ((storeId, file) in storeFiles) {
            // A feed that lists all its channels answers from that list whether it has any of these: reading two
            // whole guides to learn that they had none was the longest part of a playlist's refresh.
            val inFeed = askedOf(keys, listed = { epgDao.epgChannelIdsForSource(storeId) }, seen.listsItsChannels(storeId))
            if (inFeed.isEmpty()) continue
            var foundHere = 0
            val feedDedupe = FeedDedupe()
            runCatching {
                file.inputStream().use { input ->
                    val feed = XmltvParser.parse(
                        input,
                        onChannel = { _, _, _ -> },
                        wanted = { key, startMs, stopMs ->
                            when {
                                stopMs <= pastCutoffFor(key) || startMs >= to -> XmltvWanted.NOTHING
                                EpgDescriptionWindow.keeps(startMs, stopMs, from = textsFrom, to = textsTo) -> XmltvWanted.ALL
                                else -> XmltvWanted.TITLE
                            }
                        },
                        onPortion = { if (givesWay) yieldToViewer() },
                        onProgramme = { p ->
                            if (feedDedupe.accept(p.channelKey, p.startMs, p.stopMs, p.title)) {
                                collected.getOrPut(p.channelKey) { ArrayList() }.add(
                                    EpgProgrammeEntity(
                                        sourceId = storeId,
                                        epgChannelId = p.channelKey,
                                        startMs = p.startMs,
                                        stopMs = p.stopMs,
                                        title = p.title,
                                        description = p.description,
                                    ).withDetails(p.details),
                                )
                                foundHere++
                                if (++pending >= CACHE_FILL_FLUSH) flush()
                            }
                        },
                        channelFilter = inFeed,
                    )
                    seen.setListsItsChannels(storeId, feed.listsItsChannels)
                }
            }.onFailure { Log.w("EpgRepository", "cacheFill parse failed storeId=$storeId (other sources unaffected)", it) }
        }

        flush()
        // Report handled ONLY if the cache actually yielded programmes for a requested id. A fresh cache
        // that contains none of them (stale file, or a channel whose programmes weren't in the earlier
        // tee'd download) must fall through to a network re-sync — the match is now persisted, so the
        // re-sync's channel filter includes it and will fetch the missing schedule. Returning true here
        // used to leave a just-matched channel permanently empty with no fallback.
        insertedTotal > 0
    }

    /**
     * Fill guide gaps left by a catalog sync that finished after the guide sync started.
     *
     * [refreshUrl] filters the feed down to the channels the user owns, and reads that set **once**,
     * at the start. Sync a playlist and a guide at the same time and every channel the playlist
     * hadn't written yet is treated as "not mine" and skipped — the sync still reports success, and
     * the missing programmes stay missing until the user happens to re-sync EPG. (Observed: a guide
     * synced alongside a Stalker import stored 130k programmes; the same feed re-synced afterwards
     * stored 220k.) The same hole opens whenever a later resync adds channels.
     *
     * This runs after a catalog sync and repairs it **from the cached feed — no network**. Only
     * channels with no guide data at all are considered, so a normal resync finds nothing and does no
     * work beyond one indexed query. Returns the number of channels it filled.
     *
     * Deliberately never starts a download: EPG is opt-in, and no cache means the user hasn't synced
     * a guide for this feed yet.
     */
    suspend fun fillGuideGapsForSource(sourceId: Long): Int = withContext(workDispatcher(Dispatchers.IO)) {
        // Nothing to repair before the user has ever synced a guide — and without this the query
        // below would return every channel the source has.
        if (bulkInsertHelper.tableIsEmpty("epg_programmes")) return@withContext 0
        val missing = channelDao.epgChannelIdsWithoutProgrammes(sourceId)
            .filterTo(HashSet()) { it.isNotBlank() }
        if (missing.isEmpty()) return@withContext 0

        // Most channels without guide data are not a gap at all — their tvg-id simply isn't in any
        // feed the user subscribes to (observed in the field: 760 of 11,527). Parsing the whole
        // cached XMLTV for those takes ~14s and will never find anything, so don't repeat an attempt
        // that already came up empty against the same missing set and the same cache files. Held in
        // memory only: one wasted pass per process is a fair price for never persisting a decision
        // that could go stale.
        val fingerprint = "${missing.size}|${missing.hashCode()}|${cacheFingerprint()}"
        if (futileGapFills[sourceId] == fingerprint) {
            Log.d("EpgRepository", "guide gap fill sourceId=$sourceId skipped — same gap and same cache as the last empty attempt")
            return@withContext 0
        }
        Log.i("EpgRepository", "guide gap fill sourceId=$sourceId channelsWithoutProgrammes=${missing.size}")
        val filled = runCatching { storeProgrammesForIdsFromCache(missing, givesWay = true) }
            .onFailure { Log.w("EpgRepository", "guide gap fill failed sourceId=$sourceId", it) }
            .getOrDefault(false)
        // A false return means no fresh cache, or the cache genuinely carries nothing for these ids
        // (they may simply not be in this feed) — either way there is nothing more to do offline.
        val remaining = if (filled) channelDao.epgChannelIdsWithoutProgrammes(sourceId).size else missing.size
        val repaired = (missing.size - remaining).coerceAtLeast(0)
        Log.i("EpgRepository", "guide gap fill done sourceId=$sourceId repaired=$repaired stillMissing=$remaining")
        if (repaired == 0) futileGapFills[sourceId] = fingerprint else futileGapFills.remove(sourceId)
        repaired
    }

    /** Per-source fingerprint of the last gap fill that found nothing — see [fillGuideGapsForSource]. */
    private val futileGapFills = java.util.concurrent.ConcurrentHashMap<Long, String>()

    /** Identifies the current set of usable cache files, so a new/refreshed guide invalidates a skip. */
    private fun cacheFingerprint(): String {
        val now = System.currentTimeMillis()
        return context.cacheDir.listFiles()
            ?.filter { isUsableEpgCache(it.name, it.length(), it.lastModified(), now, CACHE_TTL_MS) }
            ?.sortedBy { it.name }
            ?.joinToString(",") { "${it.name}:${it.length()}:${it.lastModified()}" }
            .orEmpty()
    }

    /** Every programme the guides above [storeId] hold, as [programmeKey]s: about 12 bytes each while a sync runs. */
    private suspend fun higherGuidesKeys(storeId: Long): LongSet? = runCatching {
        val priority = epgSources.priority()
        val higher = storedGuides().filter { it != storeId && priority.isAbove(it, storeId) }
        val set = LongSet()
        db.useReaderConnection { connection ->
            connection.usePrepared("SELECT epgChannelId, startMs FROM epg_programmes WHERE sourceId = ?") { statement ->
                for (id in higher) {
                    statement.bindLong(1, id)
                    while (statement.step()) set.add(programmeKey(statement.getText(0), statement.getLong(1)))
                    statement.reset()
                }
            }
        }
        set.takeIf { higher.isNotEmpty() }
    }.getOrNull()

    /**
     * Gives the freed pages back to the device. SQLite keeps a file at its largest size, so the space the
     * description window and the prune free stayed taken until this. Runs once after an update brought the
     * window, then only when at least [COMPACT_MIN_FREE] and a quarter of the file are free, and always only
     * with room for the copy SQLite writes while compacting.
     */
    private suspend fun compactIfBloated() = withContext(workDispatcher(Dispatchers.IO)) {
        runCatching {
            db.useWriterConnection { connection ->
                val pageSize = connection.usePrepared("PRAGMA page_size") { s -> if (s.step()) s.getLong(0) else 0L }
                val pages = connection.usePrepared("PRAGMA page_count") { s -> if (s.step()) s.getLong(0) else 0L }
                val free = connection.usePrepared("PRAGMA freelist_count") { s -> if (s.step()) s.getLong(0) else 0L }
                val freeBytes = free * pageSize
                val usedBytes = (pages - free) * pageSize
                val room = context.cacheDir.usableSpace
                // Once after the description window came in: the text it dropped left half-empty pages, not free ones.
                val marker = java.io.File(context.noBackupFilesDir, COMPACT_MARKER)
                val bloated = freeBytes >= COMPACT_MIN_FREE && free * COMPACT_SHARE >= pages
                // A new install never held that text: its first guide needs no rewriting of the whole database.
                if (!marker.exists() && neverUpdated()) runCatching { marker.createNewFile() }
                if ((bloated || !marker.exists()) && room > usedBytes * 2) {
                    val startedAt = SystemClock.elapsedRealtime()
                    connection.execSQL("VACUUM")
                    // The copy went through the write-ahead log: give that space back too.
                    connection.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() }
                    runCatching { marker.createNewFile() }
                    Log.i("EpgRepository", "database compacted from=${pages * pageSize / MB}MB ms=${SystemClock.elapsedRealtime() - startedAt}")
                }
            }
        }.onFailure { Log.w("EpgRepository", "Unable to compact the database", it) }
    }

    /** Installed and not updated since. */
    private fun neverUpdated(): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.firstInstallTime == info.lastUpdateTime
    }.getOrDefault(false)

    /** At app start: a downloaded guide is let go an hour after its sync, not a day later at the next one. */
    suspend fun sweepCaches() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        sweepOrphanedTempCaches(now)
        // A guide that has not been refreshed for weeks (a deleted playlist, a profile nobody opens) is only
        // ever pruned by its own sync, which never comes: whatever ended three weeks ago goes from the disk.
        runCatching { epgDao.prune(now - STALE_GUIDE_MS) }
    }

    /** The log a sync wrote through, given back once it is done: it held tens of megabytes between syncs. */
    private suspend fun trimLog() = withContext(workDispatcher(Dispatchers.IO)) {
        runCatching { db.useWriterConnection { c -> c.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() } } }
            .onFailure { Log.w("EpgRepository", "Unable to trim the database log", it) }
    }

    /** An InputStream that mirrors every byte it reads into [out] — lets us parse a download while caching it. */
    private class TeeInputStream(
        private val src: java.io.InputStream,
        private val out: java.io.OutputStream,
    ) : java.io.InputStream() {
        override fun read(): Int { val b = src.read(); if (b >= 0) out.write(b); return b }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = src.read(b, off, len); if (n > 0) out.write(b, off, n); return n
        }
        override fun close() = src.close() // the caller owns [out] (closed by its own use{})
    }

    /** Drop a removed EPG source's stored programmes, and the downloaded file they could be filled from again. */
    suspend fun clear(storeId: Long) = withContext(Dispatchers.IO) {
        finished = null
        cacheFile(storeId).delete()
        seen.forget(storeId)
        epgDao.clearSource(storeId)
        epgDao.clearChannelsForSource(storeId)
    }

    companion object {
        /**
         * How a Stalker portal's own guide is addressed where a URL is expected. Not a real scheme and
         * never fetched: the EPG machinery — the sources list, the sync worker, the staleness check,
         * the error line — is all keyed by a source's URL, so giving the portal guide one lets it reuse
         * every bit of that instead of growing a parallel path with its own screen and its own bugs.
         */
        private const val STALKER_GUIDE_SCHEME = "stalker://"

        fun stalkerGuideUrl(sourceId: Long): String = "$STALKER_GUIDE_SCHEME$sourceId"

        /** The playlist id inside a [stalkerGuideUrl], or null when this is an ordinary feed URL. */
        fun stalkerSourceIdOf(url: String): Long? =
            url.takeIf { it.startsWith(STALKER_GUIDE_SCHEME) }?.removePrefix(STALKER_GUIDE_SCHEME)?.trim()?.toLongOrNull()

        // Keep up to ~7 days of just-aired programmes so the Guide can browse a long catch-up archive
        // (still bounded, and ultimately limited by how much past data the EPG feed actually provides —
        // many xmltv.php feeds only return 1–2 days of past programmes, so storage rarely reaches 7 days).
        private const val WINDOW_BACK_MS = 7L * 24 * 60 * 60 * 1000
        private const val STALE_GUIDE_MS = 21L * 24 * 60 * 60 * 1000
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** On top of a channel's archive days: its oldest programme often started the evening before. */
        private const val ARCHIVE_MARGIN_MS = 12L * 60 * 60 * 1000

        /**
         * How much finished guide a channel that cannot replay it keeps.
         *
         * It exists for the player overlay's "Before" slot and for a programme that has only just
         * ended, so it needs to cover a long film and nothing more. Everything past this is history
         * no user of that channel has any way to watch.
         */
        private const val RECENT_PAST_MS = 6L * 60 * 60 * 1000
        private const val MB = 1024L * 1024
        private const val COMPACT_MIN_FREE = 64L * MB
        private const val COMPACT_SHARE = 4
        private const val COMPACT_MARKER = "guide-compacted-1"
        // WINDOW_AHEAD_MS used to be a hard-coded 48h here. It is now [SettingsRepository.guideDaysToKeep],
        // because two days was throwing away most of what providers actually send: the grid could only
        // scroll two days, and two days after a sync the guide was empty. See [guideAheadMs].
        private const val QUERY_CHUNK = 500

        /** Programmes read from the cached feed before they are written and let go. */
        private const val CACHE_FILL_FLUSH = 2_000
        private const val UPSERT_PROGRAMME_SQL =
            "INSERT OR REPLACE INTO `epg_programmes` (`id`,`sourceId`,`epgChannelId`,`startMs`,`stopMs`,`title`,`description`," +
                "`contentHash`,`categories`,`year`,`rating`,`lengthMin`,`episode`) VALUES (nullif(?, 0),?,?,?,?,?,?,?,?,?,?,?,?)"

        /** No indexed column among these, so none of the four indexes is rewritten. */
        private const val REWRITE_PROGRAMME_SQL =
            "UPDATE `epg_programmes` SET `title` = ?, `description` = ?, `contentHash` = ?, `categories` = ?, `year` = ?, " +
                "`rating` = ?, `lengthMin` = ?, `episode` = ? WHERE `id` = ?"

        /** Rows written at a time by a refresh nobody waits for. */
        private const val CHUNK_BACKGROUND = 1_000

        // A downloaded guide is kept an hour, for the matching and gap filling right after a sync; a day of it
        // was over a hundred megabytes of the app's size on a playlist with four guides.
        private const val CACHE_TTL_MS = 60L * 60 * 1000
        private const val PROGRESS_PROGRAMME_STEP = 500
        private const val EPG_DOWNLOAD_ATTEMPTS = 3

        // Upper bound on programme (id, hash) entries kept in memory during an incremental EPG sync.
        // ~28 bytes a tracked programme (ProgrammeHashTracker's primitive arrays), so 400k is ≈11 MB —
        // close to what the old 100k boxed cap took. Channels beyond it fall back to write-through
        // (correct via the natural-key unique index + REPLACE), losing skip-unchanged for this run.
        private const val MAX_TRACKED_PROGRAMMES = 400_000
    }
}

/**
 * Those of [keys] a kept feed may have programmes for: the ones among its channels' ids, once the feed is known to list
 * every channel it has programmes for ([listsAll]). Otherwise only reading it tells, and all of them stay.
 */
internal suspend fun askedOf(keys: Set<String>, listed: suspend () -> List<String>, listsAll: Boolean): Set<String> =
    if (listsAll) listed().filterTo(HashSet()) { it in keys } else keys

/** Decision for one parsed programme, from [ProgrammeHashTracker.observe]. */
internal sealed interface ProgrammeDecision {
    data object New : ProgrammeDecision
    /** [sameTimes]: only what it says is different, not when it is on. */
    class Changed(val id: Long, val sameTimes: Boolean) : ProgrammeDecision
    data object Unchanged : ProgrammeDecision
    data object WriteThrough : ProgrammeDecision
}

/**
 * Memory-bounded replacement for the old whole-source programme hash map. Hashes are loaded lazily
 * per EPG channel (an indexed point query on the natural key) and only while the total entry count
 * stays under [maxEntries]; channels first seen after that are handled write-through. For a fresh
 * source nothing is loaded — the per-channel state only dedupes repeats inside the feed itself.
 *
 * Stored rows are kept as four primitive arrays per channel, sorted by start time (≈28 bytes a
 * programme). The old boxed `HashMap<Long, Pair<Long, Int>>` cost ≈100, which is why the cap had to
 * be 100,000 — and a 135,000-programme guide then rewrote everything past the cap on every sync.
 */
/** One programme of one guide channel as a 64-bit number (FNV-1a over the id, then the start). */
internal fun programmeKey(epgChannelId: String, startMs: Long): Long {
    var h = FNV_OFFSET
    for (c in epgChannelId) h = (h xor c.code.toLong()) * FNV_PRIME
    return (h xor startMs) * FNV_PRIME
}

private const val FNV_OFFSET = -0x340d631b7bdddcdbL
private const val FNV_PRIME = 0x100000001b3L

/** What a portal crawl brought: every programme, and for each channel the first and last start among them. */
internal class CrawledProgrammes {
    private val keys = LongSet()
    private val spans = HashMap<String, LongArray>()

    fun add(epgChannelId: String, startMs: Long) {
        keys.add(programmeKey(epgChannelId, startMs))
        val span = spans.getOrPut(epgChannelId) { longArrayOf(startMs, startMs) }
        span[0] = minOf(span[0], startMs)
        span[1] = maxOf(span[1], startMs)
    }

    /** A stored start the crawl covers and no longer has. Outside the span it asked about, nothing is known. */
    fun replaces(epgChannelId: String, startMs: Long): Boolean {
        val span = spans[epgChannelId] ?: return false
        return startMs in span[0]..span[1] && !keys.contains(programmeKey(epgChannelId, startMs))
    }
}

/** A set of longs on one open-addressed array: about 12 bytes an entry instead of about 50 for HashSet<Long>. */
private class LongSet {
    private var keys = LongArray(INITIAL)
    private var used = BooleanArray(INITIAL)
    private var size = 0

    /** Adds [value]; false when it was already there. */
    fun add(value: Long): Boolean {
        if ((size + 1) * LOAD_DEN > keys.size * LOAD_NUM) grow()
        var i = slot(value, keys.size)
        while (used[i]) {
            if (keys[i] == value) return false
            i = (i + 1) and (keys.size - 1)
        }
        used[i] = true
        keys[i] = value
        size++
        return true
    }

    fun contains(value: Long): Boolean {
        var i = slot(value, keys.size)
        while (used[i]) {
            if (keys[i] == value) return true
            i = (i + 1) and (keys.size - 1)
        }
        return false
    }

    private fun grow() {
        val oldKeys = keys
        val oldUsed = used
        keys = LongArray(oldKeys.size * 2)
        used = BooleanArray(oldKeys.size * 2)
        for (j in oldKeys.indices) {
            if (!oldUsed[j]) continue
            var i = slot(oldKeys[j], keys.size)
            while (used[i]) i = (i + 1) and (keys.size - 1)
            used[i] = true
            keys[i] = oldKeys[j]
        }
    }

    private fun slot(value: Long, capacity: Int): Int {
        val h = (value xor (value ushr HASH_SHIFT)) * HASH_MUL
        return (h ushr HASH_SHIFT).toInt() and (capacity - 1)
    }

    private companion object {
        const val INITIAL = 16
        const val LOAD_NUM = 3
        const val LOAD_DEN = 4
        const val HASH_SHIFT = 32
        const val HASH_MUL = -0x61c8864680b583ebL
    }
}

internal class ProgrammeHashTracker(
    private val dao: tv.own.owntv.core.database.dao.EpgDao,
    private val sourceId: Long,
    private val freshSource: Boolean,
    private val maxEntries: Int,
) {
    /** One channel's stored rows (sorted by start) plus what this run has seen and added. */
    private class ChannelState(val starts: LongArray, val stops: LongArray, val ids: LongArray, val hashes: IntArray) {
        val seen = BooleanArray(starts.size)
        /**
         * Start times first met in this run (new rows) — a repeat of one is the feed's own duplicate. Primitive:
         * on a fresh guide every programme lands here, and boxed Longs in a HashSet ran a 192 MB heap out.
         */
        val added = LongSet()
        /** The feed delivered at least one programme for this channel this run. */
        var reached = false
    }

    private val byChannel = HashMap<String, ChannelState>()
    private val untrackedChannels = HashSet<String>()
    private var entries = 0
    var overflowed = false
        private set

    /**
     * Loads the source's stored rows in one ordered read, straight into the per-channel arrays.
     * Asking channel by channel as the feed reaches each one was thousands of queries — on a TV about
     * ten seconds of a re-sync. Stops before [maxEntries]; a channel it did not reach is still loaded
     * on its own by [observe].
     */
    suspend fun preload(db: tv.own.owntv.core.database.OwnTVDatabase) {
        if (freshSource) return
        db.useReaderConnection { connection ->
            connection.usePrepared(
                "SELECT epgChannelId, startMs, id, contentHash, stopMs FROM epg_programmes WHERE sourceId = ? ORDER BY epgChannelId, startMs",
            ) { statement ->
                statement.bindLong(1, sourceId)
                var channel: String? = null
                var starts = LongArray(64)
                var stops = LongArray(64)
                var ids = LongArray(64)
                var hashes = IntArray(64)
                var n = 0
                fun flush() {
                    val key = channel ?: return
                    byChannel[key] = ChannelState(starts.copyOf(n), stops.copyOf(n), ids.copyOf(n), hashes.copyOf(n))
                    entries += n
                    n = 0
                }
                while (statement.step()) {
                    val key = statement.getText(0)
                    if (key != channel) {
                        flush()
                        if (entries >= maxEntries) return@usePrepared
                        channel = key
                    }
                    if (n == starts.size) {
                        starts = starts.copyOf(n * 2)
                        stops = stops.copyOf(n * 2)
                        ids = ids.copyOf(n * 2)
                        hashes = hashes.copyOf(n * 2)
                    }
                    starts[n] = statement.getLong(1)
                    ids[n] = statement.getLong(2)
                    hashes[n] = statement.getLong(3).toInt()
                    stops[n] = statement.getLong(4)
                    n++
                }
                flush()
            }
        }
    }

    /** [earlier] is the hash the row had while it still kept its text; the same as [hash] when it keeps it now. */
    suspend fun observe(channel: String, startMs: Long, stopMs: Long, hash: Int, earlier: Int): ProgrammeDecision {
        if (channel in untrackedChannels) return ProgrammeDecision.WriteThrough
        val state = byChannel[channel] ?: run {
            if (entries >= maxEntries) {
                untrackedChannels.add(channel)
                if (!overflowed) {
                    overflowed = true
                    Log.w("EpgRepository", "EPG hash tracker cap ($maxEntries) reached for sourceId=$sourceId — further channels sync write-through")
                }
                return ProgrammeDecision.WriteThrough
            }
            val rows = if (freshSource) emptyList() else dao.epgHashesForChannel(sourceId, channel).sortedBy { it.startMs }
            ChannelState(
                LongArray(rows.size) { rows[it].startMs },
                LongArray(rows.size) { rows[it].stopMs },
                LongArray(rows.size) { rows[it].id },
                IntArray(rows.size) { rows[it].contentHash },
            ).also {
                entries += rows.size
                byChannel[channel] = it
            }
        }
        state.reached = true
        // A second programme at the same start on the same channel in THIS feed (feeds list e.g.
        // "Mass" and "Live: Mass" at one start time): the first wins. Letting the later one overwrite
        // it made the stored row alternate between the two, so it was rewritten on every sync.
        val i = state.starts.binarySearch(startMs)
        if (i < 0) {
            if (!state.added.add(startMs)) return ProgrammeDecision.Unchanged
            entries++
            return ProgrammeDecision.New
        }
        if (state.seen[i]) return ProgrammeDecision.Unchanged
        state.seen[i] = true
        val stored = state.hashes[i]
        return if (stored == hash || stored == earlier) {
            ProgrammeDecision.Unchanged
        } else {
            ProgrammeDecision.Changed(state.ids[i], sameTimes = state.stops[i] == stopMs)
        }
    }

    /**
     * Row ids of tracked programmes that existed before this run but never appeared in the feed. Only
     * channels the feed reached: a preloaded channel it sent nothing for keeps its guide, as it did when
     * channels were only loaded on arrival.
     */
    fun staleTrackedIds(): List<Long> {
        if (freshSource) return emptyList()
        val stale = ArrayList<Long>()
        for (state in byChannel.values) {
            if (!state.reached) continue
            for (i in state.starts.indices) if (!state.seen[i]) stale.add(state.ids[i])
        }
        return stale
    }
}

/**
 * Split a stored guide address into the feeds it actually names. Commas are legal inside a URL, so a
 * value is only treated as a list when every part is itself an absolute http(s) address — which also
 * keeps the Stalker portal marker URL intact. Whitespace is trimmed and duplicates dropped.
 */
fun splitGuideUrls(raw: String?): List<String> {
    val url = raw?.trim()?.takeIf { it.isNotBlank() } ?: return emptyList()
    if (',' !in url) return listOf(url)
    val parts = url.split(',').map { it.trim() }
    if (parts.any { !it.startsWith("http://", true) && !it.startsWith("https://", true) }) return listOf(url)
    return parts.distinctBy { tv.own.owntv.core.epg.GuideKey.of(it) }
}
