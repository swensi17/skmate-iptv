@file:Suppress("FunctionNaming")

package tv.own.owntv.features.movies

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.features.title.TitleActions
import tv.own.owntv.features.title.TitlePage
import tv.own.owntv.features.title.TitleUi
import tv.own.owntv.features.title.comeBackMs
import tv.own.owntv.features.title.rememberTitleUi
import tv.own.owntv.features.title.titleBackdropSize

/**
 * The film's own page on the TV. [onPlay] gets the place to start from. [goOn]: it is open over the film that plays,
 * and the main button says this and goes back to it.
 */
@Composable
internal fun MoviePage(
    movie: MovieEntity,
    vm: MovieViewModel,
    onPlay: (Long) -> Unit,
    onExit: () -> Unit,
    goOn: String? = null,
) {
    val meta = movieMetaForPage(movie, vm)
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    TitlePage(
        ui = rememberMovieUi(movie, meta, vm, titleBackdropSize),
        actions = rememberMovieActions(movie, vm, goOn, onPlay),
        trailerKey = meta?.trailerKey?.takeIf { mode.enrich && goOn == null },
        onExit = onExit,
    )
}

/** What TMDB knows of [movie], asked for while this page is on screen. */
@Composable
internal fun movieMetaForPage(movie: MovieEntity, vm: MovieViewModel): MetadataCacheEntity? {
    DisposableEffect(movie.id) {
        vm.pageOpened(movie)
        onDispose { vm.pageClosed() }
    }
    val found by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    return found?.takeIf { it.movieId == movie.id }?.cache
}

@Composable
internal fun rememberMovieUi(
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    vm: MovieViewModel,
    backdropSize: String,
): TitleUi {
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val cached by vm.cachedPosters.collectAsStateWithLifecycle()
    val info = remember(movie, meta, mode.tmdbWins, cached) {
        movieTitleInfo(movie, meta, mode.tmdbWins).let {
            it.copy(year = it.year ?: movie.parsedYear, posterUrl = it.posterUrl ?: cached[movie.id])
        }
    }
    return rememberTitleUi(info, movie.backdropUrl, meta, series = false, backdropSize)
}

@Composable
internal fun rememberMovieActions(
    movie: MovieEntity,
    vm: MovieViewModel,
    goOn: String?,
    onPlay: (Long) -> Unit,
): TitleActions {
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val progress by vm.movieProgress.collectAsStateWithLifecycle()
    val resume by vm.resumeMode.collectAsStateWithLifecycle()
    val saved = progress[movie.id]
    val watched = saved != null && vm.isMovieCompleted(saved)
    return TitleActions(
        resumeMs = comeBackMs(saved?.positionMs, goOn != null || watched, resume),
        onPlay = onPlay,
        favourite = movie.id in favourites, onFavourite = { vm.toggleFavorite(movie) },
        watched = watched.takeIf { goOn == null },
        onWatched = { if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie) },
        goOn = goOn,
    )
}
