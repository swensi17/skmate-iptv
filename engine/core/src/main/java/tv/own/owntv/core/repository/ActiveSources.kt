package tv.own.owntv.core.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

/**
 * The set of sources the Browse screens should show right now: the active profile's linked sources,
 * narrowed to the user's chosen "active playlist" ([SettingsRepository.defaultSourceId]) when one is set.
 *
 * A default of `-1` (or a default that no longer belongs to the profile) means **All playlists** — the
 * full merged view. This is purely a *display* filter: every playlist still imports and stores all of its
 * content and EPG; this only decides which source ids the grids/guide read from.
 *
 * Per-section accessors ([liveSourceIds] / [movieSourceIds] / [seriesSourceIds]) further hide sources
 * whose enabledScope marks that section Off — cache stays on disk, rows just don't surface.
 *
 * The [libraries] among them have no channels, and are here whichever playlist is chosen.
 */
data class ActiveProfileSources(
    val profileId: Long,
    val sources: List<SourceEntity>,
    val libraries: Set<Long> = emptySet(),
) {
    val sourceIds: List<Long> get() = sources.map { it.id }
    val liveSourceIds: List<Long> get() = sources.filter { it.syncLive && it.id !in libraries }.map { it.id }
    val movieSourceIds: List<Long> get() = sources.filter { it.syncMovies }.map { it.id }
    val seriesSourceIds: List<Long> get() = sources.filter { it.syncSeries }.map { it.id }

    fun sourceIdsFor(type: MediaType): List<Long> = when (type) {
        MediaType.LIVE -> liveSourceIds
        MediaType.MOVIE -> movieSourceIds
        MediaType.SERIES, MediaType.EPISODE -> seriesSourceIds
    }
}

/**
 * Reactive [ActiveProfileSources] for the current profile + active-playlist filter. Emits again whenever
 * the profile, its linked sources, or the chosen default changes, so Browse refreshes live.
 */
@Suppress("OPT_IN_USAGE")
fun activeProfileSources(
    settings: SettingsRepository,
    sourceDao: SourceDao,
): Flow<ActiveProfileSources> =
    settings.activeProfileId
        .flatMapLatest { pid ->
            if (pid < 0) {
                flowOf(ActiveProfileSources(pid, emptyList()))
            } else {
                combine(
                    sourceDao.observeForProfile(pid),
                    settings.defaultSourceId,
                    settings.hiddenSourceIds,
                    settings.librarySourceIds,
                ) { all, defaultId, hidden, libraries ->
                    // A playlist switched off is not shown at all, whichever is chosen to show.
                    val filtered = shownOf(all.filter { it.id !in hidden }, defaultId, libraries)
                    filtered.forEach(::seedSessionLimit)
                    ActiveProfileSources(pid, filtered, libraries)
                }
            }
        }
        .distinctUntilChanged()

/** The chosen playlist, or all of them, and every library beside. */
internal fun shownOf(on: List<SourceEntity>, chosen: Long, libraries: Set<Long>): List<SourceEntity> =
    if (chosen > 0 && chosen !in libraries && on.any { it.id == chosen }) {
        on.filter { it.id == chosen || it.id in libraries }
    } else {
        on
    }

/** [switchedOnSources] without the libraries: the playlists one can be chosen from. */
fun switchedOnPlaylists(settings: SettingsRepository, sourceDao: SourceDao, profileId: Long): Flow<List<SourceEntity>> =
    combine(switchedOnSources(settings, sourceDao, profileId), settings.librarySourceIds) { on, libraries ->
        on.filter { it.id !in libraries }
    }.distinctUntilChanged()

/**
 * The profile's playlists that are switched on, whichever of them is chosen to show: what the history, "continue"
 * and the last channel are read from. A playlist switched off keeps its rows, they are only not read, so switching
 * it on again brings them back.
 */
fun switchedOnSources(settings: SettingsRepository, sourceDao: SourceDao, profileId: Long): Flow<List<SourceEntity>> =
    combine(sourceDao.observeForProfile(profileId), settings.hiddenSourceIds) { all, hidden ->
        all.filter { it.id !in hidden }
    }.distinctUntilChanged()

/** The ids of [switchedOnSources]; -1, which no playlist has, when there are none. */
fun switchedOnSourceIds(settings: SettingsRepository, sourceDao: SourceDao, profileId: Long): Flow<List<Long>> =
    switchedOnSources(settings, sourceDao, profileId)
        .map { sources -> sources.map { it.id }.ifEmpty { listOf(-1L) } }
        .distinctUntilChanged()

/**
 * Tell the playback layer about a provider that allows only one stream at a time, using the value the
 * Xtream panel reported at sync (`user_info.max_connections`).
 *
 * Without this the app can only *learn* the limit by failing a tune and reading the 458 back, which means
 * one misbehaving zap after every app start. The learned cache is session-only by design (it is a guess);
 * the synced number is a fact, so it is safe to state up front.
 *
 * Hung off the shared source flow because that is the one place every screen — Home included — already
 * passes through, and it costs a set-add per source. It never *clears* the flag: a panel caught refusing
 * a second session stays flagged for the session even if it later reports a bigger number.
 */
private fun seedSessionLimit(s: SourceEntity) {
    if (s.maxConnections == 1 && s.url.isNotBlank()) {
        tv.own.owntv.core.player.LiveSessionLimit.singleSession(s.url)
    }
}

/**
 * One-shot version of [activeProfileSources] for imperative code paths: the [profileId]'s linked source
 * ids, narrowed to the active-playlist filter when one is set (else all). Empty when the profile has none.
 *
 * When [section] is set, only sources with that section's enabledScope flag On are returned.
 */
suspend fun activeSourceIds(
    settings: SettingsRepository,
    sourceDao: SourceDao,
    profileId: Long,
    section: MediaType? = null,
): List<Long> {
    val hidden = settings.hiddenSourceIds.first()
    val all = sourceDao.observeForProfile(profileId).first().filter { it.id !in hidden }
    val libraries = settings.librarySourceIds.first()
    val filtered = shownOf(all, settings.defaultSourceId.first(), libraries)
    val scoped = when (section) {
        MediaType.LIVE -> filtered.filter { it.syncLive && it.id !in libraries }
        MediaType.MOVIE -> filtered.filter { it.syncMovies }
        MediaType.SERIES, MediaType.EPISODE -> filtered.filter { it.syncSeries }
        null -> filtered
    }
    return scoped.map { it.id }
}
