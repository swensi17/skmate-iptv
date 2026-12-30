package tv.own.owntv.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import tv.own.owntv.core.util.BackgroundErrors
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.epg.GuideKey
import tv.own.owntv.core.live.LiveEpgReader
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.sync.work.EpgSyncScheduler
import tv.own.owntv.core.sync.work.EpgSyncState
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.core.settings.LogoSource
import tv.own.owntv.core.settings.SettingsRepository

/** Manage standalone EPG (XMLTV) sources: list, add (auto-sync), edit, re-sync, delete. */
class EpgSourcesViewModel(
    private val store: EpgSourceStore,
    private val epgRepository: EpgRepository,
    private val sourceRepository: SourceRepository,
    private val settings: SettingsRepository,
    private val epgDao: tv.own.owntv.core.database.dao.EpgDao,
    private val channelDao: tv.own.owntv.core.database.dao.ChannelDao,
    private val epgSyncScheduler: EpgSyncScheduler,
    private val liveEpgReader: LiveEpgReader,
) : ViewModel(BackgroundErrors.screenScope()) {

    /** An existing playlist's EPG feed, offered as a one-tap "fill from playlist" option. */
    data class PlaylistEpg(val name: String, val url: String)

    val sources: StateFlow<List<EpgSource>> =
        store.sources.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Per-source EPG auto-refresh selection (Off / Startup / staleness threshold). */
    val autoRefresh: StateFlow<Map<Long, EpgRefresh>> = settings.epgAutoRefresh
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setAutoRefresh(source: EpgSource, refresh: EpgRefresh) {
        viewModelScope.launch { settings.setEpgAutoRefresh(source.id, refresh) }
    }

    /** Where channel logos come from first; null until it is read. */
    val logoSource: StateFlow<LogoSource?> = settings.logoSource
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setLogoSource(source: LogoSource) {
        viewModelScope.launch { settings.setLogoSource(source) }
    }

    /** EPG sources whose own `<icon src>` logos replace the playlist's channel logos. */
    val useLogos: StateFlow<Set<Long>> = settings.epgUseLogos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun setUseLogos(source: EpgSource, enabled: Boolean) {
        viewModelScope.launch { settings.setEpgUseLogos(source.id, enabled) }
    }

    /**
     * A ready guide from [EpgCatalog]: switched on, it is added with its logos and a daily refresh, and
     * once it is downloaded every channel it knows by name gets its programmes and logo; switched off,
     * the feed it added is removed again.
     */
    fun setCatalogGuide(guide: EpgCatalog.Guide, on: Boolean, current: List<EpgSource>) {
        val existing = current.firstOrNull { EpgCatalog.same(guide, it) }
        if (on && existing == null) {
            add(guide.name, guide.url, autoRefresh = EpgRefresh(EpgAutoRefresh.HOURS_24), useLogos = true)
        } else if (!on && existing != null) {
            delete(existing)
        }
    }

    fun add(name: String, url: String, userAgent: String? = null, autoRefresh: EpgRefresh = EpgRefresh.OFF, useLogos: Boolean = false) {
        viewModelScope.launch {
            val source = store.add(name, url, userAgent)
            settings.setEpgAutoRefresh(source.id, autoRefresh)
            if (useLogos) settings.setEpgUseLogos(source.id, true)
            epgSyncScheduler.enqueueSync(source.id, "add")
        }
    }

    /**
     * Move [source] one place up or down the list: its guide priority. Live TV's cached now/next
     * came from the old order, so it is dropped; the Guide drops its rows itself the next time it
     * opens, because the ordered source ids it loaded from no longer match.
     */
    fun move(source: EpgSource, up: Boolean) {
        viewModelScope.launch {
            val before = store.getAll().map { it.id }
            store.move(source.id, up)
            liveEpgReader.onGuidesChanged()
            // What the feed that is now higher left to the other one is downloaded into it.
            val after = store.getAll().map { it.id }
            after.firstOrNull { id -> after.indexOf(id) < before.indexOf(id) }
                ?.let { epgSyncScheduler.enqueueSync(it, "moved") }
        }
    }

    fun resync(source: EpgSource) {
        viewModelScope.launch {
            val base = epgDao.countForSources(listOf(source.id))
            epgSyncScheduler.enqueueSync(source.id, "manual_resync", base)
        }
    }

    fun update(source: EpgSource, name: String, url: String, userAgent: String?) {
        viewModelScope.launch {
            val updated = source.copy(name = name.trim().ifBlank { source.name }, url = url.trim(), userAgent = userAgent?.trim()?.takeIf { it.isNotBlank() })
            store.update(updated)
            val base = epgDao.countForSources(listOf(updated.id))
            epgSyncScheduler.enqueueSync(updated.id, "update", base)
        }
    }

    /** Sources whose guide data is being deleted right now — the row shows a "Deleting…" status and
     *  hides its actions until the (potentially large) DELETE finishes. */
    private val _deletingIds = MutableStateFlow<Set<Long>>(emptySet())
    val deletingIds: StateFlow<Set<Long>> = _deletingIds.asStateFlow()

    fun delete(source: EpgSource) {
        if (source.id in _deletingIds.value) return
        viewModelScope.launch {
            epgSyncScheduler.cancelSync(source.id)
            _deletingIds.value = _deletingIds.value + source.id
            try {
                // NonCancellable + DB-clear-BEFORE-store-remove: a big EPG (100k+ programmes) can take a
                // while to delete. If the user leaves the screen mid-delete, finish anyway — otherwise the
                // source would already be gone from the list while its programmes were left orphaned with
                // nothing left to clean them up.
                withContext(NonCancellable) {
                    val below = store.getAll().map { it.id }.dropWhile { it != source.id }.drop(1)
                    epgRepository.clear(source.id)
                    store.remove(source.id)
                    // The feeds under it did not keep what it already held; now they answer for its channels.
                    below.forEach { epgSyncScheduler.enqueueSync(it, "source_removed") }
                    // Its programmes leave the rows and the player at once, not at the next start.
                    liveEpgReader.onGuidesChanged()
                }
            } finally {
                _deletingIds.value = _deletingIds.value - source.id
            }
        }
    }

    fun observeSync(sourceId: Long): Flow<EpgSyncState> = epgSyncScheduler.observeSync(sourceId)

    fun cancelSync(source: EpgSource) {
        epgSyncScheduler.cancelSync(source.id)
    }

    /** A source's status line: guide channels, stored programmes, and how many of the profile's
     *  channels advertise catch-up (the last is playlist-wide, shown so it's visible alongside the EPG). */
    suspend fun counts(id: Long): Triple<Int, Int, Int> {
        val channels = epgDao.countGuideChannels(listOf(id))
        val programmes = epgDao.countForSources(listOf(id))
        val pid = settings.activeProfileId.first()
        val playlistIds = if (pid < 0) emptyList() else sourceRepository.observeSources(pid).first().map { it.id }
        val catchup = if (playlistIds.isEmpty()) 0 else channelDao.countCatchup(playlistIds)
        return Triple(channels, programmes, catchup)
    }

    /** The guide a playlist brings itself, by its addresses. [listed]: those on the list, none when it is off. */
    data class PlaylistGuide(val playlist: SourceEntity, val urls: List<String>, val listed: List<EpgSource>) {
        val on: Boolean get() = listed.isNotEmpty()
    }

    /** One entry for every playlist of the profile that names a guide, on the list or taken off it. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val playlistGuides: StateFlow<List<PlaylistGuide>> = settings.activeProfileId
        .flatMapLatest { pid -> if (pid < 0) flowOf(emptyList()) else sourceRepository.observeSources(pid) }
        .combine(store.sources) { playlists, guides ->
            playlists.map { playlist ->
                val urls = epgRepository.guideUrls(playlist)
                val keys = urls.mapTo(HashSet()) { GuideKey.of(it) }
                PlaylistGuide(playlist, urls, guides.filter { GuideKey.of(it.url) in keys })
            }.filter { it.urls.isNotEmpty() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * The guide of [playlist] on or off: off, it leaves the list like any guide removed there and is not attached
     * again by a refresh; on, it is back on the list and downloaded. The other guides are not touched.
     */
    fun setPlaylistGuide(playlist: SourceEntity, on: Boolean) {
        viewModelScope.launch {
            val urls = epgRepository.guideUrls(playlist)
            val keys = urls.mapTo(HashSet()) { GuideKey.of(it) }
            val listed = store.getAll().filter { GuideKey.of(it.url) in keys }
            if (on) {
                val known = listed.mapTo(HashSet()) { GuideKey.of(it.url) }
                // A portal's own guide is asked for by hand, as when the portal is added.
                val portal = playlist.type == SourceType.STALKER
                val refresh = if (portal) EpgRefresh.OFF else EpgRefresh(EpgAutoRefresh.HOURS_24)
                urls.filterNot { GuideKey.of(it) in known }
                    .forEach { add(playlist.name, it, playlist.userAgent, refresh) }
            } else {
                store.mergeDismissed(urls)
                listed.forEach(::delete)
            }
        }
    }

    /** Playlists whose own EPG can pre-fill the add form (Xtream xmltv.php / M3U url-tvg). */
    suspend fun playlistEpgOptions(): List<PlaylistEpg> {
        val pid = settings.activeProfileId.first()
        if (pid < 0) return emptyList()
        return sourceRepository.observeSources(pid).first()
            // A comma-separated url-tvg names several feeds; offer each one on its own.
            .flatMap { src -> epgRepository.guideUrls(src).map { PlaylistEpg(src.name, it) } }
    }
}
