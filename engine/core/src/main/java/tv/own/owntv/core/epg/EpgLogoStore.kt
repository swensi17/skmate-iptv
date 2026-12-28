package tv.own.owntv.core.epg

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.EpgMatchResolver
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgChannelIcon
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.LogoSource
import tv.own.owntv.core.settings.SettingsRepository

/**
 * "Use this guide's channel logos" (Settings → EPG Sources → add/edit a feed): channel logos taken from
 * an XMLTV feed's `<channel><icon src>` instead of the ones the playlist carries. Enabled **per EPG
 * source**, so one feed can supply logos while another only supplies programmes.
 *
 * Kept as a process-wide display override rather than being written into `channels.logoUrl` on purpose:
 * the provider logo stays untouched in the database, so turning a feed's toggle off restores it instantly
 * and a catalog re-sync (which REPLACE-upserts every channel row) can't wipe the user's choice.
 *
 * A channel the user matched in Match EPG takes the logo of the guide channel it is matched **to**, not
 * of its own `tvg-id` — the same channel the guide shows for it. The active profile's Live TV matches are
 * followed for that.
 *
 * [source] (Settings › Channel logo source) says which of the two places comes first for every channel. Before both
 * stand a logo the viewer gave the channel ([custom]) and, after it, the file of its name in the viewer's folder of
 * logos ([folder]).
 *
 * All of it is Compose state, so choosing another source, flipping a toggle or finishing an EPG sync recomposes
 * every logo on screen: another address is another picture, nothing of the old one is kept.
 */
object EpgLogoStore {

    /** Normalized EPG channel id → feed icon URL. Empty when no EPG source has logos enabled. */
    var icons by mutableStateOf<Map<String, String>>(emptyMap())
        internal set

    /** Every connected guide's logos, for channels the playlist gave none (normalized id → URL). */
    var guideIcons by mutableStateOf<Map<String, String>>(emptyMap())
        internal set

    /** Where logos are taken from first. */
    var source by mutableStateOf(LogoSource.AUTO)
        internal set

    /** Every guide's logos by id and by name; filled only while the guide comes first ([LogoSource.GUIDE]). */
    internal var guideFirst by mutableStateOf(GuideLogos.EMPTY)

    /** The active profile's Live TV matches; empty until [start] has read them. */
    internal var matches by mutableStateOf(EpgMatchResolver(emptyMap()))

    /** The active profile's own channel logos (Live TV → channel menu → Channel logo): item key → address or [OwnLogo.GUIDE]. */
    var custom by mutableStateOf<Map<String, String>>(emptyMap())
        internal set

    /** The viewer's folder of logos (Settings › Logo folder); empty with none set, or while it cannot be read. */
    var folder by mutableStateOf(LogoFolder.NONE)
        internal set

    /** Files of [folder] that did not open: their channels show the logo they had before. */
    internal var unreadable by mutableStateOf<Set<String>>(emptySet())

    private val again = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private class Loaded(
        val source: LogoSource,
        val icons: Map<String, String>,
        val guideIcons: Map<String, String>,
        val guideFirst: GuideLogos,
    )

    /** Follow the setting, the guides and their stored logos, and the matches. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(
        scope: CoroutineScope,
        settings: SettingsRepository,
        epgDao: EpgDao,
        customize: CustomizationStore,
        guides: EpgSourceStore,
        files: LogoFiles,
        sharedGuides: () -> Set<String>,
    ) {
        scope.launch {
            combine(
                settings.logoSource.distinctUntilChanged(),
                settings.epgUseLogos.distinctUntilChanged(),
                guides.sources.map { list -> list.map { it.id to it.url } }.distinctUntilChanged(),
            ) { from, enabled, list -> from to GuideLogos.Order(list, enabled, runCatching(sharedGuides).getOrDefault(emptySet())) }
                .flatMapLatest { (from, order) ->
                    // A big guide has tens of thousands of rows: read and sorted out off the thread that draws.
                    epgDao.observeAllChannelIcons().conflate().map { rows -> load(from, order, rows) }
                }
                .flowOn(Dispatchers.Default)
                .collect {
                    source = it.source
                    // An equal map is not set again: every logo on screen would be drawn anew.
                    if (icons != it.icons) icons = it.icons
                    if (guideIcons != it.guideIcons) guideIcons = it.guideIcons
                    guideFirst = it.guideFirst
                }
        }
        scope.launch {
            settings.activeProfileId
                .flatMapLatest { profileId -> customize.observe(profileId, MediaType.LIVE) }
                .collectLatest {
                    // Its lookup tables are built once per lineup: off the main thread, not in the first frame.
                    val resolver = withContext(Dispatchers.Default) { it.epgMatchResolver.also(EpgMatchResolver::warm) }
                    matches = resolver
                    custom = files.shown(it.itemLogos)
                }
        }
        scope.launch {
            combine(
                settings.logoFolder.distinctUntilChanged(),
                merge(files.drives(), again).onStart { emit(Unit) },
            ) { place, _ -> place }
                .conflate()
                .collect { place ->
                    val read = files.folder(place, folder)
                    // The same names again leave what did not open aside: it would be asked for without end.
                    if (read !== folder) {
                        folder = read
                        unreadable = emptySet()
                    }
                }
        }
    }

    private fun load(from: LogoSource, order: GuideLogos.Order, rows: List<EpgChannelIcon>) = Loaded(
        from,
        GuideLogos.of(rows.filter { order.isEnabled(it.sourceId) }, order, names = false).urls(),
        GuideLogos.of(rows, order, names = false).urls(),
        if (from == LogoSource.GUIDE) GuideLogos.of(rows, order, names = true) else GuideLogos.EMPTY,
    )

    /**
     * Match EPG's "Include guide logos": turn "Use this guide's logos" on for every EPG source that has an
     * icon for one of [epgChannelIds], so each of those matched channels shows its guide logo. Never turns
     * anything off.
     */
    suspend fun includeLogosFor(settings: SettingsRepository, epgDao: EpgDao, epgChannelIds: Collection<String>) {
        val ids = epgChannelIds.mapNotNull { it.trim().lowercase().takeIf(String::isNotEmpty) }.distinct()
        if (ids.isEmpty()) return
        // SQLite caps bound parameters; a bulk run can match thousands of channels.
        val sources = ids.chunked(500).flatMap { epgDao.sourcesWithIconsFor(it) }.toSet()
        sources.forEach { settings.setEpgUseLogos(it, true) }
    }

    /** A guide's logo for [channel] when the playlist has none: whatever guide it is matched to. */
    fun guideIconFor(channel: ChannelEntity): String? {
        if (guideIcons.isEmpty()) return null
        matches.epgIdFor(channel)?.let { id -> guideIcons[id.trim().lowercase()]?.let { return it } }
        return channel.epgChannelId?.takeIf { it.isNotBlank() }?.let { guideIcons[it.trim().lowercase()] }
    }

    /** The logo a guide channel itself carries (Match EPG lists them), from any connected guide. */
    fun iconForGuideId(epgChannelId: String): String? = epgChannelId.trim().lowercase().let { id -> icons[id] ?: guideIcons[id] }

    /** Look into [folder] again: it was picked anew, or a file of it is gone. */
    fun readFolderAgain() {
        again.tryEmit(Unit)
    }

    /** [folder] once it is the one at [place]: a folder just picked takes a moment to be read. */
    suspend fun folderAt(place: String): LogoFolder = snapshotFlow { folder }.first { it.place == place }

    /** The picture at [address] did not open. One of [folder] steps aside, and the folder is looked at again. */
    fun onLogoFailed(address: String) {
        if (address in unreadable || folder.logos.none { it.address == address }) return
        unreadable = unreadable + address
        readFolderAgain()
    }

    /** The user's own logo for [channel]. */
    private fun ownFor(channel: ChannelEntity): String? {
        if (custom.isEmpty()) return null
        val own = custom[tv.own.owntv.core.customize.CustomizeKeys.channel(channel)] ?: return null
        return if (own == OwnLogo.GUIDE) guideLogoFor(channel) else own
    }

    /** The logo of the guide channel [channel] is matched to, whichever guide has one; its own `tvg-id` comes after. */
    fun guideLogoFor(channel: ChannelEntity): String? =
        listOfNotNull(matches.epgIdFor(channel), channel.epgChannelId).firstNotNullOfOrNull(::iconForGuideId)

    /** The file of the channel's name in [folder]: the name on screen first, then the playlist's. */
    private fun folderLogoFor(channel: ChannelEntity): String? {
        if (folder.isEmpty) return null
        val address = folder.find(channel.name) ?: folder.find(channel.matchName)
        return address?.takeIf { it !in unreadable }
    }

    /** The feed icon for [channel], or null when there is none / no feed has logos enabled. */
    private fun iconFor(channel: ChannelEntity): String? {
        if (icons.isEmpty()) return null
        matches.epgIdFor(channel)?.let { id -> icons[id.trim().lowercase()]?.let { return it } }
        val own = channel.epgChannelId
        if (own.isNullOrBlank()) return null
        return icons[own.trim().lowercase()]
    }

    /** What [channel] shows: the user's own logo, the folder's, then in the order the user chose ([source]). */
    fun logoFor(channel: ChannelEntity): String? {
        (ownFor(channel) ?: folderLogoFor(channel))?.let { return it }
        val playlist = channel.logoUrl?.takeIf { it.isNotBlank() }
        return when (source) {
            LogoSource.AUTO -> iconFor(channel) ?: playlist ?: guideIconFor(channel)
            LogoSource.PLAYLIST -> playlist ?: iconFor(channel) ?: guideIconFor(channel)
            LogoSource.GUIDE ->
                guideFirst.find(listOf(matches.epgIdFor(channel), channel.epgChannelId), normalName(channel.matchName))
                    ?: playlist
        }
    }

    /** Names as the matcher writes them: worked out once each, a logo is asked for every time its row is drawn. */
    private val normalNames = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun normalName(name: String): String {
        if (normalNames.size > MAX_NAMES) normalNames.clear()
        return normalNames.getOrPut(name) { EpgMatcher.normalizeForEpg(name) }
    }

    private const val MAX_NAMES = 8192
}

/**
 * The logo to show for this channel: the user's own one when set, the file of its name in the folder of logos, then
 * the playlist's or a guide's in the order chosen in Settings ([EpgLogoStore.logoFor]). Use this everywhere a channel
 * logo is displayed or handed to the player — `logoUrl` alone always means "what the playlist said".
 */
val ChannelEntity.displayLogoUrl: String?
    get() = EpgLogoStore.logoFor(this)

/** The logo as a link another app can open (a system search): a picture on this device is not one, the playlist's is. */
val ChannelEntity.linkedLogoUrl: String?
    get() = displayLogoUrl?.takeIf(OwnLogo::isLink) ?: logoUrl
