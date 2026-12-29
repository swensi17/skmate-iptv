@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.ui.components.rowType

private const val MINUTE_MS = 60_000L
private const val AHEAD = 12

/** The channels of the chosen category. On a wide window the categories stand beside them. */
@Composable
internal fun MobileChannels(playback: MobilePlayback, wide: Boolean, docked: Boolean, onManage: () -> Unit, onProgramme: (ChannelEntity) -> Unit, onAddPlaylist: () -> Unit) {
    val vm = playback.models.live
    val rail by vm.railItems.collectAsStateWithLifecycle()
    val counts by vm.railCounts.collectAsStateWithLifecycle()
    val selected by vm.selectedKey.collectAsStateWithLifecycle()
    val hasSources by vm.hasLiveSources.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val channels = vm.channels.collectAsLazyPagingItems()
    val categories = shownCategories(MediaType.LIVE, rail, counts, selected, R.string.content_category_all_channels, onManage, vm::select)
    // Kept here, above both arrangements: a turned tablet stays at the same channel.
    val state = remember(selected, query) { LazyListState() }
    if (!hasSources) {
        MobileEmpty(
            stringResource(R.string.content_epg_add_playlist_first), MobileArt.PLAYLIST, action = stringResource(R.string.setup_add_playlist), onAction = onAddPlaylist,
        )
        return
    }
    val list: @Composable (Modifier) -> Unit = { modifier ->
        CategoryPages(categories, vm::select, modifier) {
            ChannelList(vm, playback, channels, query, state, docked, onProgramme, Modifier)
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            MobileCategoryList(categories, vm::select, Modifier.width(categoriesWidth))
            list(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            MobileCategoryStrip(categories, vm::select, Modifier.padding(vertical = 4.dp))
            list(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ChannelList(
    vm: LiveViewModel,
    playback: MobilePlayback,
    channels: LazyPagingItems<ChannelEntity>,
    query: String,
    state: LazyListState,
    docked: Boolean,
    onProgramme: (ChannelEntity) -> Unit,
    modifier: Modifier,
) {
    val now by vm.nowProgrammes.collectAsStateWithLifecycle()
    val playing by vm.previewChannel.collectAsStateWithLifecycle()
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val recording by vm.recordingChannelIds.collectAsStateWithLifecycle()
    val numbers by vm.showChannelNumbers.collectAsStateWithLifecycle()
    val playlists by vm.providerNames.collectAsStateWithLifecycle()
    val nowMs = rememberMinute()
    var menuFor by remember { mutableStateOf<ChannelEntity?>(null) }
    val star = rememberFavouriteTap(vm)
    val archive by vm.catchupActive.collectAsStateWithLifecycle()
    if (docked) FollowEffect(playing?.id, channels, state)
    NowPlayingEffect(vm, channels, state, nowMs)
    val refresh = channels.loadState.refresh
    if (channels.itemCount == 0) {
        if (refresh is LoadState.Loading) MobileLoading(modifier) else MobileEmpty(emptyText(query), if (query.isBlank()) MobileArt.CHANNELS else MobileArt.SEARCH, modifier)
        return
    }
    QuickTaps {
        MobileList(modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            items(channels.itemCount, key = channels.itemKey { it.id }, contentType = channels.rowType("channel")) { index ->
                val channel = channels[index]
                if (channel == null) {
                    // Not read yet, but it takes its place: with a channel hidden the list is read anew and must not move.
                    Spacer(Modifier.height(ChannelRowHeight))
                    return@items
                }
                MobileChannelRow(
                    channel,
                    ChannelRowState(
                        now = now[channel.id], nowMs = nowMs, playing = playback.shown && playback.live && playing?.id == channel.id,
                        favourite = channel.id in favourites, recording = channel.id in recording, number = numbers,
                        playlist = playlists[channel.sourceId],
                    ),
                    onOpen = {
                        val here = docked && playback.shown && playback.live && !archive && playing?.id == channel.id
                        if (here) playback.whole() else playback.channel(channel, channels.itemSnapshotList.items)
                    },
                    onMenu = { menuFor = channel },
                    onFavourite = { star(channel) },
                )
            }
        }
    }
    menuFor?.let { channel ->
        MobileChannelMenu(channel, playback, onProgramme = onProgramme, onDismiss = { menuFor = null })
    }
}

@Composable
private fun emptyText(query: String): String =
    if (query.isBlank()) stringResource(R.string.content_no_channels_here) else stringResource(R.string.content_no_channels_found, query)

/** The channel was changed over the whole screen: the list beside the picture is found at that one. */
@Composable
private fun FollowEffect(playing: Long?, channels: LazyPagingItems<ChannelEntity>, state: LazyListState) = LaunchedEffect(playing, state) {
    val at = channels.itemSnapshotList.indexOfFirst { it != null && it.id == playing }
    val rows = state.layoutInfo.visibleItemsInfo
    if (at >= 0 && rows.isNotEmpty() && rows.none { it.index == at }) state.scrollToItem((at - 1).coerceAtLeast(0))
}

/** Asks for the programmes of the rows on screen (and a few below), once the list rests, and again every minute. */
@Composable
private fun NowPlayingEffect(vm: LiveViewModel, channels: LazyPagingItems<ChannelEntity>, state: LazyListState, minute: Long) {
    fun visible(): List<ChannelEntity> {
        val rows = state.layoutInfo.visibleItemsInfo
        val first = rows.firstOrNull()?.index ?: return emptyList()
        val last = (rows.last().index + AHEAD).coerceAtMost(channels.itemCount - 1)
        return (first..last).mapNotNull { if (it < channels.itemCount) channels.peek(it) else null }
    }
    LaunchedEffect(state, channels) {
        snapshotFlow { Triple(state.isScrollInProgress, state.firstVisibleItemIndex, channels.itemCount) }
            .distinctUntilChanged()
            .collect { (scrolling, _, count) -> if (!scrolling && count > 0) vm.ensureNowPlaying(visible()) }
    }
    LaunchedEffect(minute) { visible().takeIf { it.isNotEmpty() }?.let(vm::refreshNowPlaying) }
}

/** The time, stepping once a minute, as the progress under a programme needs it. */
@Composable
internal fun rememberMinute(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            now = System.currentTimeMillis()
        }
    }
    return now
}
