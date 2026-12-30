@file:Suppress("FunctionNaming")

package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.HeadlineTitle
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.title.nameOver
import tv.own.owntv.features.title.titleBackdropSize
import tv.own.owntv.ui.components.FilmFace
import tv.own.owntv.ui.components.FilmWait
import tv.own.owntv.ui.components.OwnTVSpinner

/** What the engine says while a film opens; [length] and [ahead] in milliseconds. */
internal class FilmSigns(val isPlaying: Boolean, val isBuffering: Boolean, val length: Long, val ahead: Long)

/** Tells the first picture of a film from what the film before it still says. */
internal class FilmStartRules {
    private var hasStopped = false

    /** How long [now] has to last for the film to count as begun; null: it still opens. */
    fun begunAfter(now: FilmSigns): Long? {
        val flows = now.isPlaying && !now.isBuffering
        if (!flows) hasStopped = true
        return when {
            flows && hasStopped -> 0L
            // Still the film before, or one opened on pause.
            flows || (!now.isBuffering && now.length > 0) -> LEFTOVER_MS
            else -> null
        }
    }

    companion object {
        /** How far the opening has come: its length is known, then the first seconds of it are here. */
        fun share(now: FilmSigns): Float {
            if (now.length <= 0) return FIRST
            return KNOWN + (now.ahead.toFloat() / ENOUGH_MS).coerceIn(0f, 1f) * REST
        }

        const val LEFTOVER_MS = 1_200L
        const val FIRST = 0.06f
        private const val KNOWN = 0.5f
        private const val REST = 0.4f
        private const val ENOUGH_MS = 4_000f
    }
}

/** The opening of the film on screen: how far it has [come], and whether its picture [isOver] the wait. */
@Stable
internal class FilmStart(isOver: Boolean, private var item: Any?) {
    var isOver by mutableStateOf(isOver)
        private set
    var come by mutableFloatStateOf(FilmStartRules.FIRST)
        private set

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun follow(engine: PlaybackEngine, now: Any?) {
        if (item != now) {
            item = now
            come = FilmStartRules.FIRST
            isOver = false
        }
        if (isOver) return
        val rules = FilmStartRules()
        combine(
            engine.isPlaying, engine.buffering, engine.duration, engine.bufferedMs, engine.error,
        ) { plays, waits, length, ahead, error ->
            FilmSigns(plays, waits, length, ahead) to (error != null)
        }.map { (signs, hasFailed) ->
            come = maxOf(come, FilmStartRules.share(signs))
            if (hasFailed) 0L else rules.begunAfter(signs)
            // What is loaded grows all the time: the count goes on through it.
        }.distinctUntilChanged().transformLatest<Long?, Unit> { after ->
            if (after != null) {
                delay(after)
                emit(Unit)
            }
        }.first()
        isOver = true
    }
}

/** Null for what has no page of its own: a channel, a recording. */
@Composable
internal fun rememberFilmStart(engine: PlaybackEngine, source: MainSection?): FilmStart? {
    if (source != MainSection.MOVIES && source != MainSection.SERIES) return null
    val meta by engine.currentMeta.collectAsStateWithLifecycle()
    val item = meta.contentKey ?: meta.title
    val start = remember(engine) { FilmStart(isOver = engine.isUnderWay(), item) }
    LaunchedEffect(engine, item) { start.follow(engine, item) }
    return start
}

/** Come back to from the small player: there is nothing to wait for. */
private fun PlaybackEngine.isUnderWay() = !buffering.value && (isPlaying.value || position.value > 0)

/** The opening of the film on screen, for the controls over it: till then the wait is told by the film's name. */
internal val LocalFilmStart = compositionLocalOf<FilmStart?> { null }

/** The circle of a film that waits for more; none while its name fills with light. */
@Composable
internal fun FilmSpinner() {
    if (LocalFilmStart.current?.isOver != false) OwnTVSpinner(sizeDp = 56)
}

/** The wait before the film or the episode [engine] opens, over its place. */
@Composable
internal fun FilmStartWait(
    start: FilmStart,
    engine: PlaybackEngine,
    source: MainSection?,
    movies: MovieViewModel,
    series: SeriesViewModel,
) {
    val on by engine.currentMeta.collectAsStateWithLifecycle()
    val face = if (source == MainSection.SERIES) showFace(on, series) else movieFace(on, movies)
    FilmWait(face, start.come, start.isOver)
}

/** What was found of the film [name]. */
private class Found(val name: String, val meta: MetadataCacheEntity?)

@Composable
private fun movieFace(on: MediaMeta, vm: MovieViewModel): FilmFace {
    val playing by vm.playingMovie.collectAsStateWithLifecycle()
    // The model names the new film a moment after the player does.
    val movie = playing?.takeIf { it.name == on.title }
    val found by produceState<Found?>(null, movie?.id, movie?.name) {
        value = movie?.let { Found(it.name, vm.foundOf(it)) }
    }
    val told = found?.takeIf { it.name == movie?.name }
    return filmFace(on.title.orEmpty(), movie?.year, movie?.backdropUrl, told?.meta).copy(isAsked = told == null)
}

@Composable
private fun showFace(on: MediaMeta, vm: SeriesViewModel): FilmFace {
    val show by vm.playingSeries.collectAsStateWithLifecycle()
    val found by vm.playingShowMeta.collectAsStateWithLifecycle()
    val told = found?.takeIf { it.seriesId == show?.id }
    return filmFace(show?.name ?: on.title.orEmpty(), show?.year, show?.backdropUrl, told?.cache)
        .copy(line = on.shownSeason(), isAsked = told == null)
}

private fun filmFace(name: String, year: Int?, still: String?, meta: MetadataCacheEntity?) = FilmFace(
    name = nameOver(HeadlineTitle.of(name), year),
    logo = MetadataImages.logo(meta?.logoPath),
    still = still?.ifBlank { null } ?: MetadataImages.backdrop(meta?.backdropPath, titleBackdropSize),
)
