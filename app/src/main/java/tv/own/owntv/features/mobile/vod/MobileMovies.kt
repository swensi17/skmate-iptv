@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.vod

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.live.GroupActions
import tv.own.owntv.features.mobile.live.LeaveHiddenGroup
import tv.own.owntv.features.mobile.live.MobileCategories

@Composable
internal fun MobileMovies(playback: MobilePlayback, wide: Boolean, onManage: () -> Unit, onOpen: (MovieEntity) -> Unit) {
    val vm = playback.models.movies
    val rail by vm.railItems.collectAsStateWithLifecycle()
    val counts by vm.railCounts.collectAsStateWithLifecycle()
    val selected by vm.selectedKey.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val progress by vm.movieProgress.collectAsStateWithLifecycle()
    val cached by vm.cachedPosters.collectAsStateWithLifecycle()
    val movies = vm.movies.collectAsLazyPagingItems()
    LeaveHiddenGroup(rail, selected, vm::select)
    MobilePosterSection(
        movies, MobileCategories(rail, counts, selected, R.string.content_category_all_movies, GroupActions(vm::hideCategory, onManage)), vm::select, wide,
        empty = if (query.isBlank()) stringResource(R.string.content_no_movies_here) else stringResource(R.string.content_no_movies_found, query),
        art = if (query.isBlank()) MobileArt.FILMS else MobileArt.SEARCH, listKey = selected to query, id = { it.id },
        card = { movie ->
            PosterCard(
                if ((movie.year ?: movie.parsedYear) == null) movie.name else nameWithoutYear(movie.name), movie.posterUrl?.takeIf { it.isNotBlank() } ?: cached[movie.id], (movie.year ?: movie.parsedYear)?.toString(),
                movie.rating, progress[movie.id].share(), movie.id in favourites,
            )
        },
        onOpen = onOpen,
        onVisible = { shown -> vm.onPosterlessVisible(shown.filter { it.posterUrl.isNullOrBlank() }) },
    )
}

/** How much of a film has been watched, 0 when it was not started. */
internal fun PlaybackProgressEntity?.share(): Float =
    if (this == null || durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

@Composable
internal fun MobileMoviePage(movie: MovieEntity, playback: MobilePlayback, onBack: () -> Unit) {
    val vm = playback.models.movies
    LaunchedEffect(movie.id) { vm.onMovieFocused(movie) }
    val found by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val meta = found?.takeIf { it.movieId == movie.id }?.cache
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val progress by vm.movieProgress.collectAsStateWithLifecycle()
    val saved = progress[movie.id]
    val watched = saved != null && vm.isMovieCompleted(saved)
    val scope = rememberCoroutineScope()
    val resume = if (watched) null else saved?.positionMs?.takeIf { it >= RESUME_FROM_MS }
    VodPage(
        VodAbout(
            title = movie.name, poster = movie.posterUrl?.takeIf { it.isNotBlank() } ?: MetadataImages.poster(meta?.posterPath),
            backdrop = movie.backdropUrl?.takeIf { it.isNotBlank() } ?: MetadataImages.backdrop(meta?.backdropPath),
            year = movie.year ?: meta?.year, rating = movie.rating?.takeIf { it > 0 } ?: meta?.rating,
            minutes = movie.durationSecs?.let { it / SECONDS_IN_MINUTE }?.takeIf { it > 0 },
            plot = meta?.overview?.takeIf { it.isNotBlank() } ?: movie.plot,
        ),
        favourite = movie.id in favourites, onFavourite = { vm.toggleFavorite(movie) }, onBack = onBack,
        watched = watched, onWatched = { if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie) },
        actions = { PlayButtons(resume, onPlay = { at -> scope.launch { playback.movie(movie, at) } }) },
    )
}

/** Less than this is not worth coming back to. */
internal const val RESUME_FROM_MS = 10_000L
private const val SECONDS_IN_MINUTE = 60
