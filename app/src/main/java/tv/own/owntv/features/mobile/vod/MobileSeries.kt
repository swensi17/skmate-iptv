@file:Suppress("FunctionNaming", "MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.mobile.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.picks.PageOf
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileChipStrip
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.live.MobileProgress
import tv.own.owntv.features.mobile.live.shownCategories
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.series.seriesTitleInfo
import tv.own.owntv.features.title.MorePlace
import tv.own.owntv.features.title.TitleActions
import tv.own.owntv.features.title.comeBackMs
import tv.own.owntv.features.title.goOnLabel
import tv.own.owntv.features.title.rememberTitleUi
import tv.own.owntv.features.title.rememberWaits
import tv.own.owntv.features.title.shownName
import tv.own.owntv.features.title.shownYear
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
    val picks by vm.picks.collectAsStateWithLifecycle()
    val series = vm.series.collectAsLazyPagingItems()
    val categories = shownCategories(MediaType.SERIES, rail, counts, selected, R.string.content_category_all_series, onManage, vm::select)
    MobilePosterSection(
        series, categories, vm::select, wide,
        empty = if (query.isBlank()) stringResource(R.string.content_no_series_here) else stringResource(R.string.content_no_series_found, query),
        art = if (query.isBlank()) MobileArt.SHOWS else MobileArt.SEARCH, listKey = selected to query, id = { it.id },
        card = { show ->
            PosterCard(
                show.shownName, show.posterUrl?.takeIf { it.isNotBlank() } ?: cached[show.id] ?: picks.posters[show.id], posterLine(show.shownYear, show.rating),
                progress[show.id] ?: 0f, show.id in favourites,
            )
        },
        onOpen = onOpen,
        onVisible = { shown -> vm.onPosterlessVisible(shown.filter { it.posterUrl.isNullOrBlank() }) },
        rows = if (selected == LiveKey.All && query.isBlank()) picks.rows else emptyList(),
    )
}

/** A page open over an episode in the player: the button lets it go on, another episode leaves the page first. */
internal class OverPlayer(val onGoOn: () -> Unit, val onAnother: () -> Unit)

@Composable
internal fun MobileSeriesPage(show: SeriesEntity, playback: MobilePlayback, onBack: () -> Unit, place: MorePlace, over: OverPlayer? = null) {
    val vm = playback.models.series
    val meta = openShow(vm, show, fromPlayer = over != null)
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val state = episodeListState(vm, show.id)
    val episodes = state.episodes
    val scope = rememberCoroutineScope()
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val cached by vm.cachedPosters.collectAsStateWithLifecycle()
    val info = remember(show, meta, mode.tmdbWins, cached) {
        seriesTitleInfo(show, meta, mode.tmdbWins).let {
            it.copy(posterUrl = it.posterUrl ?: cached[show.id], plot = meta?.overview?.takeIf { text -> text.isNotBlank() } ?: it.plot)
        }
    }
    val waits = showWaits(vm, show, asks = mode.enrich && meta == null).and(over == null)
    val ui = rememberTitleUi(info, show.backdropUrl, meta, series = true, BACKDROP).copy(waits = waits)
    val favourite = show.id in favourites
    var whole by rememberSaveable(show.id) { mutableStateOf(false) }
    val playing by vm.playingEpisode.collectAsStateWithLifecycle()
    val current = playing?.takeIf { over != null }
    val next = current ?: remember(episodes, state.nextUp) { toPlay(episodes, state.nextUp) }
    // Specials are not counted as a season.
    val seasons = remember(episodes) { episodes.map { it.seasonNumber }.distinct().count { it > 0 } }
    val inPlayer = over != null
    val offered = mode.enrich.and(!inPlayer)
    val clip = phoneTrailer(ui.takeIf { mode.enrich }, meta, inPlayer)
    VodPage(
        ui, picture = ui.backdrop != null || mode.enrich,
        actions = next?.let {
            val resume by vm.resumeMode.collectAsStateWithLifecycle()
            val left = comeBackMs(state.progress[it.id]?.positionMs, current != null || it.id in state.done, resume)
            TitleActions(
                left, onPlay = { at -> if (over != null) over.onGoOn() else playback.episode(it, at) },
                favourite = favourite, onFavourite = { vm.toggleFavorite(show) }, goOn = current?.let { goOnLabel(vm) },
            )
        },
        favourite = favourite, onFavourite = { vm.toggleFavorite(show) }, onBack = onBack,
        seasons = if (seasons > 0) pluralStringResource(R.plurals.home_trending_seasons, seasons, seasons) else null,
        clip = clip, clipKey = meta.trailerToWatch(offered),
        more = phoneMore(PageOf(null, show, meta?.tmdbId), mode.enrich, place),
        rows = {
            episodeRows(state, vm, whole, onAll = { whole = true }) { ep ->
                clip?.stop()
                if (over != null && ep.id == current?.id) over.onGoOn() else scope.launch { playPicked(ep, playback, over?.onAnother) }
            }
        },
    )
}

/** Nothing has been said of [show] yet. */
@Composable
private fun showWaits(vm: SeriesViewModel, show: SeriesEntity, asks: Boolean): Boolean {
    val answered by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    return rememberWaits(show.id, answered?.seriesId, asks)
}

/** What the button on the page plays: the next to watch, or, once all of them are seen, the show from its start. */
internal fun toPlay(episodes: List<EpisodeEntity>, nextUp: Long?): EpisodeEntity? =
    episodes.firstOrNull { it.id == nextUp } ?: episodes.minWithOrNull(EpisodeOrder.episodes)

/** An episode picked from the list, from its saved place unless the settings say never; the page over the player goes first. */
private suspend fun playPicked(episode: EpisodeEntity, playback: MobilePlayback, leavePage: (() -> Unit)? = null) {
    val series = playback.models.series
    val never = series.resumeMode.value == SettingsRepository.ResumeMode.NEVER
    val at = if (never) 0L else series.savedPositionMs(episode)
    leavePage?.invoke()
    playback.episode(episode, at)
}

/** The episodes of the open show, as they stand beside the player. */
@Composable
internal fun MobileEpisodes(playback: MobilePlayback, modifier: Modifier = Modifier) {
    val vm = playback.models.series
    val state = episodeListState(vm)
    val scope = rememberCoroutineScope()
    MobileList(modifier.fillMaxWidth()) { episodeRows(state, vm, whole = true, onAll = {}) { ep -> scope.launch { playPicked(ep, playback) } } }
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
private fun episodeListState(vm: SeriesViewModel, show: Long? = null): EpisodeListState {
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val season by vm.selectedSeason.collectAsStateWithLifecycle()
    val progress by vm.episodeProgress.collectAsStateWithLifecycle()
    val done by vm.completedEpisodeIds.collectAsStateWithLifecycle()
    val nextUp by vm.nextUpEpisodeId.collectAsStateWithLifecycle()
    val loading by vm.episodesLoading.collectAsStateWithLifecycle()
    val failure by vm.episodesFailure.collectAsStateWithLifecycle()
    val opened by vm.openedSeries.collectAsStateWithLifecycle()
    // Under the page of another show the view model holds that one's episodes.
    val isOther = show != null && opened?.id != show
    return EpisodeListState(if (isOther) emptyList() else episodes, season, progress, done, nextUp, loading || isOther, failure)
}

/** The episodes of the season on screen; of a long one, unless [whole], those around the next to watch: the page goes on under them. */
private fun LazyListScope.episodeRows(
    state: EpisodeListState,
    vm: SeriesViewModel,
    whole: Boolean,
    onAll: () -> Unit,
    onPlay: (EpisodeEntity) -> Unit,
) {
    val seasons = inOrder(state.episodes.map { it.seasonNumber })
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
                seasons, seasons.indexOf(season), { if (it == 0) stringResource(R.string.content_season_specials) else stringResource(R.string.content_season, it) }, vm::selectSeason,
                Modifier.fillMaxWidth(), PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) { it }
        }
    } else {
        item { Spacer(Modifier.height(12.dp)) }
    }
    val all = state.episodes.filter { it.seasonNumber == season }.sortedBy { it.episodeNumber }
    val shown = if (whole) all else around(all, all.indexOfFirst { it.id == state.nextUp })
    items(shown, key = { "e${it.id}" }) { episode ->
        EpisodeRow(episode, state.progress[episode.id].share(), episode.id in state.done, episode.id == state.nextUp) { onPlay(episode) }
    }
    if (shown.size < all.size) {
        item(key = "all") {
            MobileButton(stringResource(R.string.title_all_episodes, all.size), onAll, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), filled = false)
        }
    }
}

/** The seasons as they are watched, the specials (season 0) after the rest. */
internal fun inOrder(seasons: List<Int>): List<Int> = seasons.distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it }

/** Eight of [all] with the one at [next] among the first of them; a season not much longer than that stays whole. */
internal fun <T> around(all: List<T>, next: Int): List<T> {
    if (all.size <= FEW_EPISODES + 2) return all
    val from = (next - 1).coerceIn(0, all.size - FEW_EPISODES)
    return all.subList(from, from + FEW_EPISODES)
}

private const val FEW_EPISODES = 8

@Composable
private fun EpisodeRow(episode: EpisodeEntity, progress: Float, done: Boolean, next: Boolean, onClick: () -> Unit) {
    val accent = mobileAccent
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp))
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
