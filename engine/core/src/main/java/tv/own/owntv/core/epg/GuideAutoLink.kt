package tv.own.owntv.core.epg

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.workDispatcher
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.repository.programmeKey
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Links channels to guide channels by name after a guide download, without the user pressing "Match EPG".
 *
 * Many playlists carry no `tvg-id` at all (only names), so no guide reaches them on its own; OwnTV left
 * that to a button and a review dialog per channel. Here every confident name match
 * ([EpgMatcher.AUTO_THRESHOLD]) of the active profile's channels is saved as that channel's match, then
 * its programmes (and, through [EpgLogoStore], its logo) are filled from the guide file just downloaded.
 * Matches the user set or removed stay theirs: a channel that already has a match is never touched, and
 * the doubtful matches are still left to "Match EPG".
 */
class GuideAutoLink(
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val customize: CustomizationStore,
    private val channelDao: ChannelDao,
    private val epgDao: EpgDao,
    private val epgRepository: EpgRepository,
    private val profileDao: ProfileDao,
    private val epgSources: EpgSourceStore,
    private val spare: SpareGuide,
    private val categoryDao: CategoryDao,
    private val missedNames: MissedNames = MissedNames(null),
) {
    private fun guideCandidates() = GuideCandidates(epgDao) { epgSources.priority() }

    /** One at a time: a playlist and a guide finishing together each scanned everything, and lost one another's notes. */
    private val running = Mutex()

    /**
     * Links what it can and returns how many channels it linked. Never throws. Without [force] only when there is
     * something new to link: other names, or, after a guide download ([guideCame]), other channels with programmes.
     */
    suspend fun run(force: Boolean = true, guideCame: Boolean = false): Int = running.withLock { link(force, guideCame) }

    /** The channels and the guides' names of one run: both lists are long, so each is read once. */
    private inner class Lists(val pid: Long, val playlistIds: List<Long>) {
        private var readChannels: List<ChannelEntity>? = null
        private var readCandidates: List<GuideCandidate>? = null

        suspend fun channels(): List<ChannelEntity> =
            readChannels ?: channelDao.allForSources(playlistIds, MAX_RELINK_SCAN).also { readChannels = it }

        suspend fun candidates(): List<GuideCandidate> = readCandidates ?: guideCandidates().all().also { readCandidates = it }

        suspend fun filled(): Set<String> = fullIds(candidates())

        /** Programmes from the guide file for channels linked just now: which have some is to be read anew. */
        suspend fun fill(ids: Set<String>) {
            epgRepository.storeProgrammesForIdsFromCache(ids)
            readCandidates = null
        }

        suspend fun key(cust: SectionCustomizations) = LinkKey(
            names = listOf(
                pid,
                playlistIds.sorted(),
                // Beyond the longest list read here only the number is known.
                channelDao.countAll(playlistIds).first(),
                LinkKey.ofChannels(channels()),
                LinkKey.ofGuides(candidates()),
                cust.epgMatches.size,
                // A new version may match better.
                CoreBuildInfo.versionCode,
            ).joinToString("|"),
            hidden = cust.hiddenItems.keys.hashCode().toString(),
            filled = LinkKey.ofFilled(filled()).toString(),
        )
    }

    private suspend fun link(force: Boolean, guideCame: Boolean): Int = runCatching {
        // Right after onboarding the first guide finishes before the new profile is marked active; the
        // only profile on the device is that one, so its channels are linked now rather than on the next
        // launch (which is when the guide used to appear on a fresh install).
        val pid = settings.activeProfileId.first().takeIf { it >= 0 }
            ?: profileDao.getAllOnce().singleOrNull()?.id
            ?: return 0
        val playlistIds = sourceDao.sourceIdsForProfile(pid)
        if (playlistIds.isEmpty()) return 0
        val lists = Lists(pid, playlistIds)
        dropOutdated(lists)
        // Not until every guide has been downloaded once (or has failed). A channel whose own id lives in a
        // guide still on its way looked unmatched, was linked by name to another guide, and that link then
        // overrode the playlist's id for good: the programme shown was not what the channel played.
        // The spare guide does not count: it may never be downloaded at all.
        if (epgSources.getAll().any { it.lastSyncAt == null && it.lastError == null && !spare.isSpare(it) }) return 0
        clearOldLinks(lists)
        dropGone(pid)
        val cust = customize.observe(pid, MediaType.LIVE).first()
        // At start-up it only runs when something changed since the last scan: channels that never match
        // were scored against the whole guide on every launch, minutes of every core on a weak TV.
        val step = lists.key(cust).step(settings.guideAutoLinkKey(), force, guideCame)
        if (step == LinkKey.Step.NOTHING) {
            askSpare(lists)
            return 0
        }
        val linked = if (step == LinkKey.Step.ALL) linkByName(lists, cust) else 0
        val moved = relinkEmpty(lists) + linkZoneCopies(lists)
        // Counted with the links just made: without them the next launch saw a change and scanned it all again.
        settings.setGuideAutoLinkKey(lists.key(customize.observe(pid, MediaType.LIVE).first()).written())
        Log.i(TAG, "linked $linked channels by name, $moved off empty guide entries")
        askSpare(lists)
        linked + moved
    }.getOrElse {
        Log.w(TAG, "auto-link failed", it)
        0
    }

    private suspend fun linkByName(lists: Lists, cust: SectionCustomizations): Int {
        val pid = lists.pid
        // A new version may match better, and so may a guide given another place in the list.
        val guides = programmeKey(CoreBuildInfo.versionCode.toString(), LinkKey.ofGuides(lists.candidates()))
        val missed = HashSet(missedNames.of(guides))
        val known = missed.size
        val outcome = EpgAutoMatcher(channelDao, guideCandidates()).match(
            cust, lists.channels(), lists.candidates(), applyWithoutProgrammes = true, minScore = EpgMatcher.AUTO_THRESHOLD, missed = missed,
        )
        if (missed.size != known) missedNames.keep(guides, missed)
        val matches = outcome.applied.mapNotNull { (key, epgId) ->
            epgId.trim().lowercase().takeIf { it.isNotEmpty() }?.let { key to it }
        }.toMap()
        if (matches.isEmpty()) return 0
        customize.update(pid, MediaType.LIVE) { it.copy(epgMatches = it.epgMatches + matches) }
        remember(pid, matches)
        // The download kept only programmes of channels linked at that moment; fill the new links from
        // the guide file it left in the cache (no network).
        lists.fill(matches.values.toSet())
        return matches.size
    }

    /**
     * A guide can list a channel it gives no schedule ("Евроспорт" with a `<channel>` and not one `<programme>`), and
     * the playlist's own id or the link made here may point at exactly that entry. Such a channel is linked to the
     * entry of the same name in the next guide that has programmes for it. When its own id gets a schedule again,
     * [dropOutdated] gives it back. A link the user picked is never touched.
     */
    private suspend fun relinkEmpty(lists: Lists): Int {
        val pid = lists.pid
        val state = state(lists)
        val dry = state.channels.filter { ch ->
            val id = state.guideId(ch)
            id != null && id !in state.full && state.mayRelink(ch)
        }
        // A download asks for these ids: with no programme by now they have none in any guide.
        val asked = state.channels.mapNotNullTo(HashSet()) { state.guideId(it) }
        state.channels.mapNotNullTo(asked) { it.epgChannelId?.trim()?.lowercase() }
        val pool = state.candidates.filter { it.hasProgrammes || it.epgChannelId.trim().lowercase() !in asked }
        val standIns = withContext(workDispatcher(Dispatchers.Default)) { GuideGaps.standIns(dry, pool) }
        if (standIns.isEmpty()) return 0
        lists.fill(standIns.values.flatten().toSet())
        val full = lists.filled()
        val moved = standIns.mapNotNull { (ch, ids) ->
            ids.firstOrNull { it in full }?.let { CustomizeKeys.channel(ch) to it }
        }.toMap()
        if (moved.isEmpty()) return 0
        customize.update(pid, MediaType.LIVE) { it.copy(epgMatches = it.epgMatches + moved) }
        remember(pid, moved)
        return moved.size
    }

    /** Copies of a network for other time zones that no guide has a programme for take the network's ([ZoneCopies]). */
    private suspend fun linkZoneCopies(lists: Lists): Int {
        val pid = lists.pid
        val state = state(lists)
        val groups = categoryDao.observe(lists.playlistIds, MediaType.LIVE).first().associate { it.id to it.name }
        val zones = state.candidates.associate {
            it.epgChannelId.trim().lowercase() to EpgMatcher.tzShift(it.displayName ?: it.epgChannelId)
        }
        val links = withContext(workDispatcher(Dispatchers.Default)) {
            ZoneCopies.links(state.channels.filter(state::mayRelink), { groups[it.categoryId] }) { ch, copy ->
                state.guideId(ch)?.takeIf { id ->
                    // Linked here by name to the network itself: right programme, wrong hours.
                    id in state.full && (copy == null || zones[id] == copy.hours || !state.linkedHere(ch))
                }
            }
        }
        val fresh = links.mapKeys { CustomizeKeys.channel(it.key) }
            .filter { (key, link) -> state.cust.zoneShifts[key] != link.written() || state.cust.epgMatches[key] != link.guideId }
        if (fresh.isEmpty()) return 0
        val matches = fresh.mapValues { it.value.guideId }
        customize.update(pid, MediaType.LIVE) {
            it.copy(epgMatches = it.epgMatches + matches, zoneShifts = it.zoneShifts + fresh.mapValues { e -> e.value.written() })
        }
        remember(pid, matches)
        return fresh.size
    }

    /** The guides are in: are there still so many empty channels that the spare one is worth its download? */
    private suspend fun askSpare(lists: Lists) {
        if (!spare.mayAsk()) return
        val state = state(lists)
        spare.request(GuideGaps.worthSpare(state.channels) { ch -> state.guideId(ch)?.let { it in state.full } != true })
    }

    /** What the links are decided from. [full] are the guide ids with a programme now or later. */
    private class State(
        val cust: SectionCustomizations,
        val channels: List<ChannelEntity>,
        val candidates: List<GuideCandidate>,
        val full: Set<String>,
        private val mine: Map<String, String>,
    ) {
        fun guideId(ch: ChannelEntity): String? =
            (cust.epgMatchResolver.epgIdFor(ch) ?: ch.epgChannelId)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        /** The guide comes from a link made by this class, or from another channel's link by name. */
        fun linkedHere(ch: ChannelEntity): Boolean {
            val link = cust.epgMatches[CustomizeKeys.channel(ch)]
            return if (link == null) cust.epgMatchResolver.epgIdFor(ch) != null else mine[CustomizeKeys.channel(ch)] == link
        }

        /** Not a channel whose guide the user picked. */
        fun mayRelink(ch: ChannelEntity): Boolean = cust.epgMatches[CustomizeKeys.channel(ch)] == null || linkedHere(ch)
    }

    private suspend fun state(lists: Lists): State {
        val candidates = lists.candidates()
        return State(
            cust = customize.observe(lists.pid, MediaType.LIVE).first(),
            channels = lists.channels(),
            candidates = candidates,
            full = fullIds(candidates),
            mine = settings.guideAutoMatches().filter { it.startsWith("${lists.pid}\t") }
                .associate { entry -> entry.split('\t').let { it[1] to it.last() } },
        )
    }

    private fun fullIds(candidates: List<GuideCandidate>): Set<String> =
        candidates.filter { it.hasProgrammes }.mapTo(HashSet()) { it.epgChannelId.trim().lowercase() }

    /**
     * Undoes the links this class made for channels whose own id from the playlist has programmes by now:
     * the guide carrying it arrived after the link, or the playlist changed the id. A link the user picked
     * is not on the list, and stays.
     */
    private suspend fun dropOutdated(lists: Lists) {
        val pid = lists.pid
        val mine = settings.guideAutoMatches().filter { it.startsWith("$pid\t") }
        if (mine.isEmpty()) return
        val byKey = mine.associate { entry -> entry.split('\t').let { it[1] to it.last() } }
        val matches = customize.observe(pid, MediaType.LIVE).first().epgMatches
        val withProgrammes = lists.filled()
        val outdated = lists.channels().mapNotNull { ch ->
            val key = CustomizeKeys.channel(ch)
            val linked = byKey[key] ?: return@mapNotNull null
            val own = ch.epgChannelId?.trim()?.lowercase().orEmpty()
            key.takeIf { matches[key] == linked && own != linked && own in withProgrammes }
        }.toSet()
        if (outdated.isEmpty()) return
        customize.update(pid, MediaType.LIVE) { it.copy(epgMatches = it.epgMatches - outdated) }
        val gone = outdated.mapTo(HashSet()) { "$pid\t$it\t${byKey[it]}" }
        settings.setGuideAutoMatches(settings.guideAutoMatches() - gone)
        Log.i(TAG, "${outdated.size} links by name dropped: the channel's own guide id has programmes now")
    }

    /**
     * Undoes the links this class made to guide channels no guide has any more: their guide was removed. The link
     * kept the channel from every other guide, so its programme stayed empty for good.
     */
    private suspend fun dropGone(pid: Long) {
        val mine = settings.guideAutoMatches().filter { it.startsWith("$pid\t") }
        if (mine.isEmpty()) return
        // No guide at all right now: nothing to link to instead.
        if (epgDao.guideChannelNames(1).isEmpty()) return
        val byKey = mine.associate { entry -> entry.split('\t').let { it[1] to it.last() } }
        // The ids are bound twice in one query, and SQLite allows 999.
        val known = byKey.values.distinct().chunked(KNOWN_CHUNK).flatMapTo(HashSet()) { epgDao.knownGuideIds(it) }
        val gone = goneLinks(byKey, customize.observe(pid, MediaType.LIVE).first().epgMatches, known)
        if (gone.isEmpty()) return
        customize.update(pid, MediaType.LIVE) { it.copy(epgMatches = it.epgMatches - gone) }
        settings.setGuideAutoMatches(settings.guideAutoMatches() - gone.mapTo(HashSet()) { "$pid\t$it\t${byKey[it]}" })
        Log.i(TAG, "${gone.size} links to a removed guide dropped")
    }

    /**
     * Once per profile: links made before this version were not recorded, so a name link from a guide in another
     * time zone stayed over the playlist's own id for ever. Every link on a channel whose own id has programmes
     * is taken off, and kept aside.
     */
    private suspend fun clearOldLinks(lists: Lists) {
        val pid = lists.pid
        if (pid.toString() in settings.clearedGuideProfiles()) return
        val withProgrammes = lists.filled()
        if (withProgrammes.isEmpty()) return // nothing downloaded yet: try again later
        val matches = customize.observe(pid, MediaType.LIVE).first().epgMatches
        val channels = lists.channels()
        if (channels.isEmpty()) return
        val over = linksOverOwnId(
            channels.map { CustomizeKeys.channel(it) to it.epgChannelId },
            matches,
            withProgrammes,
        )
        if (over.isNotEmpty()) customize.update(pid, MediaType.LIVE) { it.copy(epgMatches = it.epgMatches - over) }
        settings.markGuideCleared(pid.toString(), over.mapTo(HashSet()) { "$pid\t$it\t${matches[it]}" })
        Log.i(TAG, "${over.size} old guide links over the playlist's own id removed")
    }

    private suspend fun remember(pid: Long, links: Map<String, String>) {
        val fresh = links.map { (key, id) -> "$pid\t$key\t$id" }
        val kept = settings.guideAutoMatches().filterNot { entry ->
            entry.startsWith("$pid\t") && entry.substringAfter('\t').substringBeforeLast('\t') in links
        }
        settings.setGuideAutoMatches(kept.toSet() + fresh)
    }

    companion object {
        /** The channels (key to own id) whose link hides an own id that has programmes. */
        internal fun linksOverOwnId(
            channels: List<Pair<String, String?>>,
            matches: Map<String, String>,
            withProgrammes: Set<String>,
        ): Set<String> = channels.mapNotNullTo(HashSet()) { (key, tvg) ->
            val own = tvg?.trim()?.lowercase().orEmpty()
            val linked = matches[key]?.trim()?.lowercase()
            key.takeIf { linked != null && linked != own && own in withProgrammes }
        }

        /** Of the links made here ([mine], key to guide id), those still in [matches] whose id is not in [known]. */
        internal fun goneLinks(
            mine: Map<String, String>,
            matches: Map<String, String>,
            known: Set<String>,
        ): Set<String> = mine.filterTo(HashMap()) { (key, id) -> matches[key] == id && id !in known }.keys

        private const val KNOWN_CHUNK = 400
        private const val MAX_RELINK_SCAN = 20_000
        private const val TAG = "GuideAutoLink"
    }
}
