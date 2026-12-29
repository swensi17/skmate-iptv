package tv.own.owntv.features.title

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.features.movies.MoviePage
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.series.seriesTitleInfo
import tv.own.owntv.player.PlaybackEngine

/** The film on screen waits under its own page: what comes back lets it go on, if it was going before. */
@Composable
internal fun rememberWaitingFilm(player: PlaybackEngine): () -> Unit {
    val wasPlaying = remember(player) { player.isPlaying.value }
    LaunchedEffect(player) { if (wasPlaying) player.togglePlayPause() }
    return { if (wasPlaying && !player.isPlaying.value) player.togglePlayPause() }
}

/** The page of the library, opened from the player over the film that waits there. */
@Composable
internal fun playingMoviePage(vm: MovieViewModel, player: PlaybackEngine, onDismiss: () -> Unit) {
    val movie by vm.playingMovie.collectAsStateWithLifecycle()
    val goOn = rememberWaitingFilm(player)
    val close = {
        onDismiss()
        goOn()
    }
    movie?.let { MoviePage(it, vm, { close() }, close, goOn = stringResource(R.string.search_continue)) }
        ?: LaunchedEffect(Unit) { onDismiss() }
}

/** The same for an episode: the page of its show, whose button goes back to the episode. */
@Composable
internal fun playingShowPage(vm: SeriesViewModel, player: PlaybackEngine, onDismiss: () -> Unit) {
    val playing by vm.playingSeries.collectAsStateWithLifecycle()
    val found by vm.playingShowMeta.collectAsStateWithLifecycle()
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val goOn = rememberWaitingFilm(player)
    val show = playing
    if (show == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val close = {
        onDismiss()
        goOn()
    }
    val meta = found?.takeIf { it.seriesId == show.id }?.cache
    val info = remember(show, meta, mode.tmdbWins) {
        seriesTitleInfo(show, meta, mode.tmdbWins).let { it.copy(year = it.year ?: show.parsedYear) }
    }
    TitlePage(
        ui = rememberTitleUi(info, show.backdropUrl, meta, series = true, titleBackdropSize),
        actions = TitleActions(
            resumeMs = null, onPlay = { close() }, favourite = show.id in favourites,
            onFavourite = { vm.toggleFavorite(show) }, goOn = goOnLabel(vm),
        ),
        trailerKey = null,
        onExit = close,
    )
}

/** "Continue S1, E2": the episode that waits. */
@Composable
internal fun goOnLabel(vm: SeriesViewModel): String {
    val episode by vm.playingEpisode.collectAsStateWithLifecycle()
    val on = episode ?: return stringResource(R.string.search_continue)
    return stringResource(
        R.string.content_resume_episode,
        stringResource(R.string.content_season_episode, on.seasonNumber, on.episodeNumber),
    )
}
