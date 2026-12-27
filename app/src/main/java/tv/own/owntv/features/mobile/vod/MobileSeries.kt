@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileChipStrip
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.wholeRow
import tv.own.owntv.features.mobile.live.GroupActions
import tv.own.owntv.features.mobile.live.LeaveHiddenGroup
import tv.own.owntv.features.mobile.live.MobileCategories
import tv.own.owntv.features.mobile.live.MobileProgress
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

@Composable
internal fun MobileSeries(playback: MobilePlayback, wide: Boolean, onManage: () -> Unit, onOpen: (SeriesEntity) -> Unit) {
    val vm = playback.models.series
    val rail by vm.railItems.collectAsStateWithLifecycle()
    val counts by vm.railCounts.collectAsStateWithLifecycle()
    val selected by vm.selectedKey.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val progress by vm.seriesProgress.collectAsStateWithLifecycle()
    val cached by vm.cachedPosters.collectAsStateWithLifecycle()
    val series = vm.series.collectAsLazyPagingItems()
    LeaveHiddenGroup(rail, selected, vm::select)
    MobilePosterSection(
        series, MobileCategories(rail, counts, selected, R.string.content_category_all_series, GroupActions(vm::hideCategory, onManage)), vm::select, wide,
        empty = if (query.isBlank()) stringResource(R.string.content_no_series_here) else stringResource(R.string.content_no_series_found, query),
        art = if (query.isBlank()) MobileArt.SHOWS else MobileArt.SEARCH, listKey = selected to query, id = { it.id },
        card = { show ->
            PosterCard(
                if ((show.year ?: show.parsedYear) == null) show.name else nameWithoutYear(show.name), show.posterUrl?.takeIf { it.isNotBlank() } ?: cached[show.id], (show.year ?: show.parsedYear)?.toString(),
                show.rating, progress[show.id] ?: 0f, show.id in favourites,
            )
        },
        onOpen = onOpen,
        onVisible = { shown -> vm.onPosterlessVisible(shown.filter { it.posterUrl.isNullOrBlank() }) },
    )
}

@Composable
internal fun MobileSeriesPage(show: SeriesEntity, playback: MobilePlayback, onBack: () -> Unit) {
    val vm = playback.models.series
    DisposableEffect(show.id) {
        vm.onSeriesFocused(show)
        vm.openSeries(show)
        onDispose { }
    }
    val found by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val meta = found?.takeIf { it.seriesId == show.id }?.cache
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val state = episodeListState(vm)
    val scope = rememberCoroutineScope()
    VodPage(
        VodAbout(
            title = show.name, poster = show.posterUrl?.takeIf { it.isNotBlank() } ?: MetadataImages.poster(meta?.posterPath),
            backdrop = show.backdropUrl?.takeIf { it.isNotBlank() } ?: MetadataImages.backdrop(meta?.backdropPath),
            year = show.year ?: meta?.year, rating = show.rating?.takeIf { it > 0 } ?: meta?.rating, minutes = null,
            plot = meta?.overview?.takeIf { it.isNotBlank() } ?: show.plot,
        ),
        favourite = show.id in favourites, onFavourite = { vm.toggleFavorite(show) }, onBack = onBack,
        actions = {
            val next = episodes.firstOrNull { it.id == state.nextUp }
            if (next != null) PlayButtons(state.progress[next.id]?.positionMs?.takeIf { it >= RESUME_FROM_MS }) { playback.episode(next, it) }
        },
        more = { episodeRows(state, vm) { ep -> scope.launch { playback.episode(ep, vm.startOf(ep)) } } },
    )
}

/** Where an episode picked from the list starts: from its saved place, unless the settings say never. */
private suspend fun SeriesViewModel.startOf(episode: EpisodeEntity): Long =
    if (resumeMode.value == SettingsRepository.ResumeMode.NEVER) 0L else savedPositionMs(episode)

/** The episodes of the open show, as they stand beside the player. */
@Composable
internal fun MobileEpisodes(playback: MobilePlayback, modifier: Modifier = Modifier) {
    val vm = playback.models.series
    val state = episodeListState(vm)
    val scope = rememberCoroutineScope()
    MobileList(modifier.fillMaxWidth()) { episodeRows(state, vm) { ep -> scope.launch { playback.episode(ep, vm.startOf(ep)) } } }
}

private data class EpisodeListState(
    val episodes: List<EpisodeEntity>,
    val season: Int,
    val progress: Map<Long, PlaybackProgressEntity>,
    val done: Set<Long>,
    val nextUp: Long?,
    val loading: Boolean,
    val failure: String?,
)

@Composable
private fun episodeListState(vm: SeriesViewModel): EpisodeListState {
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val season by vm.selectedSeason.collectAsStateWithLifecycle()
    val progress by vm.episodeProgress.collectAsStateWithLifecycle()
    val done by vm.completedEpisodeIds.collectAsStateWithLifecycle()
    val nextUp by vm.nextUpEpisodeId.collectAsStateWithLifecycle()
    val loading by vm.episodesLoading.collectAsStateWithLifecycle()
    val failure by vm.episodesFailure.collectAsStateWithLifecycle()
    return EpisodeListState(episodes, season, progress, done, nextUp, loading, failure)
}

private fun LazyListScope.episodeRows(state: EpisodeListState, vm: SeriesViewModel, onPlay: (EpisodeEntity) -> Unit) {
    val seasons = state.episodes.map { it.seasonNumber }.distinct().sorted()
    if (state.episodes.isEmpty()) {
        item {
            if (state.loading) MobileLoading() else MobileEmpty(state.failure ?: stringResource(R.string.content_no_episodes), if (state.failure != null) MobileArt.LINK else MobileArt.SHOWS)
        }
        return
    }
    val season = if (state.season in seasons) state.season else seasons.first()
    if (seasons.size > 1) {
        item {
            MobileChipStrip(
                seasons, seasons.indexOf(season), { stringResource(R.string.content_season, it) }, vm::selectSeason,
                Modifier.widthIn(max = 720.dp).fillMaxWidth(), PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) { it }
        }
    }
    items(state.episodes.filter { it.seasonNumber == season }.sortedBy { it.episodeNumber }, key = { "e${it.id}" }) { episode ->
        EpisodeRow(episode, state.progress[episode.id].share(), episode.id in state.done, episode.id == state.nextUp) { onPlay(episode) }
    }
}

@Composable
private fun EpisodeRow(episode: EpisodeEntity, progress: Float, done: Boolean, next: Boolean, onClick: () -> Unit) {
    val accent = mobileAccent
    Row(
        Modifier.wholeRow().widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp))
            .then(if (next) Modifier.background(accent.copy(alpha = 0.12f)) else Modifier)
            .clickable(onClick = felt(action = onClick)).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            episode.episodeNumber.toString(), style = MobileType.Heading, color = if (next) accent else StageColors.Dim,
            modifier = Modifier.widthIn(min = 36.dp).padding(end = 8.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(episode.name, style = MobileType.Body, color = StageColors.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            episode.plot?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MobileType.Line, color = StageColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            if (progress > 0f && !done) MobileProgress(progress, Modifier.padding(top = 6.dp))
        }
        if (done) OwnTVIcon(OwnTVIcon.CHECK, accent, Modifier.padding(start = 8.dp).size(20.dp))
    }
}
