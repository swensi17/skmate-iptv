package tv.own.owntv.core.nav

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Which nav destinations to show, for whichever app is asking.
 *
 * - **STATIC**: every browse item minus the set the user hid.
 * - **DYNAMIC** (the default): the same, minus what the active playlist has nothing for,
 *   see [MainSection.dynamicVisible].
 *   When the source picker is on "All playlists" (`defaultSourceId <= 0`) the counts are unioned
 *   across the profile's sources, so a VOD-only playlist still hides Live in the merged view.
 *   Per-section Off flags drop a section even when cached rows for it remain.
 *
 * In either mode Films and Series stand in the menu only without the hall or by the viewer's wish.
 *
 * The counts come from the reactive `countAll` DAO flows, which Room re-emits on every write, so the
 * nav updates itself right after a sync with no probe call.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NavVisibility(
    private val settings: SettingsRepository,
    private val sourceRepository: SourceRepository,
    private val channelDao: ChannelDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
) {

    /** What the nav shows right now, honouring the user's mode and hidden set. */
    fun visibleSections(): Flow<Set<MainSection>> = settings.navMenuMode
        .flatMapLatest { mode ->
            combine(dynamicCaps(), settings.navMenuHidden, settings.filmsApart) { contentBased, hidden, isApart ->
                val shown = when (mode) {
                    SettingsRepository.NavMenuMode.STATIC -> MainSection.staticVisible(hidden)
                    SettingsRepository.NavMenuMode.DYNAMIC -> contentBased - MainSection.named(hidden)
                }
                MainSection.underHall(shown, isApart)
            }
        }
        .distinctUntilChanged()

    /** The set DYNAMIC mode *would* show. Also what the settings screen's read-only rows report, so
     *  the two can never disagree about what DYNAMIC means. */
    fun dynamicCaps(): Flow<Set<MainSection>> = settings.activeProfileId
        .flatMapLatest { pid ->
            if (pid < 0) flowOf(MainSection.allBrowse)
            else sourceRepository.observeSources(pid).flatMapLatest { sources ->
                combine(settings.defaultSourceId, settings.librarySourceIds, ::Pair).distinctUntilChanged()
                    .flatMapLatest { (defaultId, libraries) -> capsFlow(sources, defaultId, libraries) }
            }
        }

    private fun capsFlow(sources: List<SourceEntity>, defaultId: Long, libraries: Set<Long>): Flow<Set<MainSection>> {
        val scoped = if (defaultId > 0 && defaultId !in libraries) sources.filter { it.id == defaultId || it.id in libraries } else sources
        val live = scoped.filter { it.syncLive && it.id !in libraries }
        if (scoped.isEmpty()) return flowOf(MainSection.allBrowse)
        val liveIds = live.map { it.id }
        val movieIds = scoped.filter { it.syncMovies }.map { it.id }
        val seriesIds = scoped.filter { it.syncSeries }.map { it.id }
        // Empty id lists would make countAll misbehave — use a sentinel that matches nothing.
        val empty = listOf(-1L)
        return combine(
            channelDao.countAll(liveIds.ifEmpty { empty }),
            movieDao.countAll(movieIds.ifEmpty { empty }),
            seriesDao.countAll(seriesIds.ifEmpty { empty }),
            sports(live),
        ) { channels, movies, series, sports ->
            MainSection.dynamicVisible(
                hasLive = liveIds.isNotEmpty() && channels > 0,
                hasMovies = movieIds.isNotEmpty() && movies > 0,
                hasSeries = seriesIds.isNotEmpty() && series > 0,
                hasSports = sports,
            )
        }
    }

    /**
     * Whether these playlists have a sport channel, or the profile follows a team. The groups are read first
     * (a few dozen names); only a playlist with no sport group has its channel names asked, once per change of
     * their number.
     */
    private fun sports(live: List<SourceEntity>): Flow<Boolean> =
        settings.activeSportsConfig.map { it.teams.isNotEmpty() }.distinctUntilChanged().flatMapLatest { followed ->
            // Before its first full import a playlist's name index is not built, and it cannot say no.
            if (followed || live.any { it.lastSyncAt == null }) return@flatMapLatest flowOf(true)
            val liveIds = live.map { it.id }
            categoryDao.observe(liveIds, MediaType.LIVE)
                .map { groups -> groups.any { SportNames.matches(it.name) } }
                .distinctUntilChanged()
                .flatMapLatest { group -> if (group) flowOf(true) else sportChannels(liveIds) }
        }.distinctUntilChanged()

    private fun sportChannels(liveIds: List<Long>): Flow<Boolean> = channelDao.countAll(liveIds)
        .distinctUntilChanged()
        .map { channels -> channels > 0 && channelDao.anyNamed(liveIds, SportNames.FTS) }
}
