package tv.own.owntv.player

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.kino.KinoStore
import tv.own.owntv.core.kino.SkipKind
import tv.own.owntv.core.kino.SkipMarks
import tv.own.owntv.core.kino.SkipMode
import tv.own.owntv.core.kino.SkipNames
import tv.own.owntv.core.kino.SkipPart
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel

/**
 * The ads and the intro of what plays: which part a button offers to leave now, and how long it has stood. A sure part
 * goes by itself once the button has stood [WAIT] seconds of the film; one the viewer came back to never does.
 */
@Stable
internal class FilmSkips(
    private val player: PlaybackEngine,
    /** Keeps another choice of the setting; it comes back as [mode]. */
    val choose: (SkipMode) -> Unit,
) {
    private class Met(val from: Double, val at: Double, val mode: SkipMode, val isAuto: Boolean)

    var marks by mutableStateOf<SkipMarks?>(null)
        private set
    var mode by mutableStateOf(SkipMode.AUTO)

    /** Nothing else stands over the film: a window, an error, the next episode. */
    var canShow by mutableStateOf(false)

    /** The part the button offers to leave; null: no button. */
    var offer by mutableStateOf<SkipPart?>(null)
        private set

    /** For how many seconds of the film it has stood; null: it waits for the viewer. */
    var waited by mutableStateOf<Double?>(null)
        private set
    private var met: Met? = null

    /** The part that plays on, by the viewer's word. */
    private var kept: Double? = null
    private val left = mutableSetOf<Double>()
    private var isHeld = false

    /** Another film: nothing of the one before counts. */
    fun begin(now: SkipMarks?) {
        marks = now?.takeIf { it.parts.isNotEmpty() }
        kept = null
        left.clear()
        clear()
    }

    private fun clear() {
        met = null
        offer = null
        waited = null
    }

    suspend fun follow() = combine(
        player.position, player.duration, player.isPlaying, snapshotFlow { listOf(marks, mode, canShow) },
    ) { at, length, isPlaying, _ -> look(at / MS, length / MS, isPlaying) }.collect { }

    fun look(at: Double, length: Double, isPlaying: Boolean) {
        val part = marks?.partAt(at, length)?.takeIf { mode.takes(it.kind) != null }
        if (part == null) kept = null
        if (part == null || !canShow || kept == part.from) {
            clear()
            return
        }
        val now = met?.takeIf { it.from == part.from && it.mode == mode }
            ?: Met(part.from, at, mode, goesItself(part)).also { met = it }
        val stood = (at - now.at).coerceAtLeast(0.0)
        offer = part
        waited = stood.takeIf { now.isAuto }
        if (now.isAuto && isPlaying && stood >= WAIT) leave()
    }

    private fun goesItself(part: SkipPart): Boolean =
        part.isSure && mode.takes(part.kind) == true && part.from !in left

    /** To the end of the part; one that ends with the film leaves its last second. */
    fun leave() {
        val part = offer ?: return
        left += part.from
        kept = part.from
        clear()
        val length = player.duration.value
        val to = (part.to * MS).toLong()
        player.seekBy((if (to >= length) length - LAST_MS else to) - player.position.value)
    }

    /** The button goes, the part plays on. */
    fun keep() {
        kept = offer?.from
        clear()
    }

    /** OK over a clear picture presses the button; held on, it does nothing more. */
    fun takesOk(repeat: Int): Boolean {
        if (repeat == 0) {
            isHeld = canShow && offer != null
            if (isHeld) leave()
        }
        return isHeld
    }

    companion object {
        const val WAIT = 4.0
        private const val MS = 1_000.0
        private const val LAST_MS = 1_000L
    }
}

/** A local, not a parameter, as [LocalFilmExtras]. Null: nothing of what is on screen is ever marked. */
internal val LocalFilmSkips = compositionLocalOf<FilmSkips?> { null }

/** The parts of what [names] says is playing; a null name: nobody marks it. */
@Composable
internal fun rememberFilmSkips(player: PlaybackEngine, names: Flow<String?>): FilmSkips {
    val store = koinInject<KinoStore>()
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    // Kept from here, not from the window of the choice: that one is gone by then.
    val skips = remember(player) { FilmSkips(player) { scope.launch { settings.setSkipParts(it) } } }
    LaunchedEffect(skips, names) {
        names.distinctUntilChanged().collectLatest { name ->
            skips.begin(null)
            if (name != null) skips.begin(store.skips(name))
        }
    }
    LaunchedEffect(skips) { settings.skipParts.collect { skips.mode = it } }
    LaunchedEffect(skips) { skips.follow() }
    return skips
}

/** Of the film or the episode the app's own player shows; a recording or a channel has none. */
@Composable
internal fun rememberFilmSkips(
    player: PlaybackEngine,
    source: MainSection?,
    movies: MovieViewModel,
    series: SeriesViewModel,
): FilmSkips {
    val metadata = koinInject<MetadataRepository>()
    filmWatch(player, source, movies)
    return rememberFilmSkips(player, remember(source, movies, series) { skipNames(source, movies, series, metadata) })
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun skipNames(
    source: MainSection?,
    movies: MovieViewModel,
    series: SeriesViewModel,
    metadata: MetadataRepository,
): Flow<String?> = when (source) {
    MainSection.MOVIES -> movies.playingMovie.transformLatest { film ->
        emit(null)
        emit(film?.let { nameOf(it, metadata) })
    }
    MainSection.SERIES ->
        combine(series.playingSeries, series.playingEpisode, ::Pair).transformLatest { (show, episode) ->
            emit(null)
            if (show != null && episode != null) emit(nameOf(show, episode, metadata))
        }
    else -> flowOf(null)
}

/** A film of the hall has its number already; one of several parts has no length of its own there. */
private suspend fun nameOf(film: MovieEntity, metadata: MetadataRepository): String? =
    if (film.id < 0) {
        SkipNames.ofHall(film.id, isWhole = film.durationSecs != null)
    } else {
        metadata.resolveMovie(film)?.tmdbId?.let(SkipNames::ofFilm)
    }

private suspend fun nameOf(show: SeriesEntity, episode: EpisodeEntity, metadata: MetadataRepository): String? =
    metadata.takeIf { episode.seriesId == show.id }?.resolveSeries(show)?.tmdbId
        ?.let { SkipNames.ofEpisode(it, episode.seasonNumber, episode.episodeNumber) }

/** What the button over a part says. */
@get:StringRes
internal val SkipKind.label: Int
    get() = when (this) {
        SkipKind.AD -> R.string.skip_part_ad
        SkipKind.INTRO -> R.string.skip_part_intro
        SkipKind.RECAP -> R.string.skip_part_recap
        SkipKind.ASK -> R.string.skip_now
    }

/** The choices of the setting, the same in the settings and in the player. */
@get:StringRes
internal val SkipMode.label: Int
    get() = when (this) {
        SkipMode.AUTO -> R.string.skip_auto
        SkipMode.ADS -> R.string.skip_ads
        SkipMode.INTROS -> R.string.skip_intros
        SkipMode.ASK -> R.string.skip_ask
        SkipMode.OFF -> R.string.skip_off
    }
