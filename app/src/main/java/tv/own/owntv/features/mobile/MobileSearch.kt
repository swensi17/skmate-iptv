@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.mobile.kit.MobileGroup
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileRisingPage
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileSearchField
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.kit.lowWindow
import tv.own.owntv.features.mobile.live.ChannelRowState
import tv.own.owntv.features.mobile.live.MobileChannelMenu
import tv.own.owntv.features.mobile.live.MobileChannelRow
import tv.own.owntv.features.mobile.live.QuickTaps
import tv.own.owntv.features.mobile.live.rememberFavouriteTap
import tv.own.owntv.features.mobile.live.rememberMinute
import tv.own.owntv.features.mobile.vod.MobilePoster
import tv.own.owntv.features.mobile.vod.PosterCard
import tv.own.owntv.features.mobile.vod.posterLine
import tv.own.owntv.features.search.SearchViewModel
import tv.own.owntv.features.title.shownName
import tv.own.owntv.features.title.shownYear
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberSystemTimeFormatter

/** One search over everything: channels, what is on, films and shows. */
@Composable
internal fun MobileSearch(playback: MobilePlayback, nav: MobileNav) {
    val vm: SearchViewModel = koinViewModel()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val waiting by vm.waiting.collectAsStateWithLifecycle()
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<ChannelEntity?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isBlank()) runCatching { focus.requestFocus() } }
    MobileRisingPage(stringResource(R.string.common_nav_search), nav::back, widest = RowsWidth) {
        Column(Modifier.fillMaxSize()) {
            MobileSearchField(
                query, vm::setQuery, Modifier.padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
                hint = stringResource(R.string.search_field_hint),
            )
            when {
                !SearchViewModel.isSearchable(query) -> SearchStart(recent, vm::setQuery, vm::clearRecentSearches)
                results.isEmpty -> if (waiting) SearchWait() else SearchNothing(query)
                else -> Results(results, playback, onOpen = { vm.rememberCurrentQuery(); nav.open(it) }, onPlayed = vm::rememberCurrentQuery) { menuFor = it }
            }
        }
    }
    menuFor?.let { MobileChannelMenu(it, playback, playback::programmeOf, onDismiss = { menuFor = null }) }
}

@Composable
private fun Results(
    results: SearchResults,
    playback: MobilePlayback,
    onOpen: (MobileRoute) -> Unit,
    onPlayed: () -> Unit,
    onMenu: (ChannelEntity) -> Unit,
) {
    val time = rememberSystemTimeFormatter()
    val live = playback.models.live
    val now by live.nowProgrammes.collectAsStateWithLifecycle()
    val favourites by live.favoriteIds.collectAsStateWithLifecycle()
    val playlists by live.providerNames.collectAsStateWithLifecycle()
    val minute = rememberMinute()
    val channels = results.channels.map { it.channel }
    LaunchedEffect(channels) { if (channels.isNotEmpty()) live.ensureNowPlaying(channels) }
    val star = rememberFavouriteTap(live)
    val state = rememberLazyListState()
    KeyboardAway(state)
    QuickTaps {
        MobileList(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = 8.dp)) {
            if (channels.isNotEmpty()) item { MobileGroup(stringResource(R.string.search_channels)) }
            items(channels, key = { "c${it.id}" }) { channel ->
                MobileChannelRow(
                    channel,
                    ChannelRowState(
                        now[channel.id], minute, playing = false, channel.id in favourites, recording = false, number = false,
                        playlist = playlists[channel.sourceId],
                    ),
                    onOpen = { onPlayed(); playback.channel(channel, channels) }, onMenu = { onMenu(channel) }, Modifier.padding(horizontal = 8.dp),
                    onFavourite = { star(channel) },
                )
            }
            posters(R.string.common_nav_movies, results.movies, { it.id }, { PosterCard(it.shownName, it.posterUrl, posterLine(it.shownYear, it.rating)) }) {
                onOpen(MobileRoute.Movie(it))
            }
            posters(R.string.common_nav_series, results.series, { it.id }, { PosterCard(it.shownName, it.posterUrl, posterLine(it.shownYear, it.rating)) }) {
                onOpen(MobileRoute.Series(it))
            }
            if (results.programmes.isNotEmpty()) item { MobileGroup(stringResource(R.string.search_on_tv)) }
            items(results.programmes, key = { "p${it.channel.id}:${it.programme.startMs}" }) { found ->
                MobileRow(
                    found.programme.title, { playback.programmeOf(found.channel) }, line = "${time(found.programme.startMs)} \u00b7 ${found.channel.name}",
                    icon = OwnTVIcon.EPG,
                )
            }
        }
    }
}

private fun <T> LazyListScope.posters(title: Int, items: List<T>, id: (T) -> Long, card: (T) -> PosterCard, onOpen: (T) -> Unit) {
    if (items.isEmpty()) return
    item { MobileGroup(stringResource(title)) }
    item {
        // On a phone held sideways a poster of the usual size would never be in sight whole.
        val low = lowWindow
        MobileStrip(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { id(it) }) { MobilePoster(card(it), { onOpen(it) }, Modifier.width(if (low) 72.dp else 112.dp)) }
        }
    }
}
