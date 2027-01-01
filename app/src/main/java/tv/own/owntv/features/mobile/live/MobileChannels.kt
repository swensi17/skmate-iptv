@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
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
import tv.own.owntv.features.live.ChannelsLook
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.ui.components.rowType

private const val MINUTE_MS = 60_000L
private const val AHEAD = 12

/** From this width the looks stand beside the categories. */
private val OneLineFrom = 600.dp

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
    val tiles = remember(selected, query) { LazyGridState() }
    val looks = phoneLooks
    val look = looks.shown(ListPrefs.look)
    if (!hasSources) {
        MobileEmpty(
            stringResource(R.string.content_epg_add_playlist_first), MobileArt.PLAYLIST, action = stringResource(R.string.setup_add_playlist), onAction = onAddPlaylist,
        )
        return
    }
    val switch: @Composable () -> Unit = { MobileLooks(looks, look, ListPrefs::lookAt, Modifier.padding(horizontal = 8.dp)) }
    val list: @Composable (Modifier) -> Unit = { modifier ->
        // Across the hours a finger goes through the time, and not to the next category.
        if (look == ChannelsLook.GRID) {
            MobileGuide(playback, onProgramme, modifier)
        } else {
            CategoryPages(categories, vm::select, modifier) {
                ChannelList(vm, playback, channels, query, ChannelPlaces(look, state, tiles), docked, onProgramme)
            }
        }
    }
    // The programme takes the place of the categories: they go over the columns.
    if (wide && look != ChannelsLook.COLUMNS) {
        Row(Modifier.fillMaxSize()) {
            MobileCategoryList(categories, vm::select, Modifier.width(categoriesWidth))
            Column(Modifier.weight(1f)) {
                switch()
                list(Modifier.weight(1f))
            }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val isOneLine = maxWidth >= OneLineFrom
            Column(Modifier.fillMaxSize()) {
                if (!isOneLine) switch()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MobileCategoryStrip(categories, vm::select, Modifier.weight(1f).padding(vertical = 4.dp))
                    if (isOneLine) switch()
                }
                list(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChannelList(
    vm: LiveViewModel,
    playback: MobilePlayback,
    channels: LazyPagingItems<ChannelEntity>,
    query: String,
    places: ChannelPlaces,
    docked: Boolean,
    onProgramme: (ChannelEntity) -> Unit,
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
    if (docked) FollowEffect(playing?.id, channels, places)
    NowPlayingEffect(vm, channels, places, nowMs)
    if (channels.itemCount == 0) {
        NoChannels(channels, query)
        return
    }
    val onAir = playing.takeIf { playback.shown && playback.live }
    var picked by remember(places.list) { mutableStateOf<ChannelEntity?>(null) }
    val isSplit = places.look == ChannelsLook.COLUMNS
    val beside = if (isSplit) channels.beside(picked, onAir) else null
    val rowState = { channel: ChannelEntity ->
        ChannelRowState(
            now = now[channel.id], nowMs = nowMs, playing = onAir?.id == channel.id,
            favourite = channel.id in favourites, recording = channel.id in recording, number = numbers,
            playlist = playlists[channel.sourceId], picked = beside?.id == channel.id,
        )
    }
    val open: (ChannelEntity) -> Unit = { channel ->
        when {
            // Beside the programme the first tap picks the channel and the next one opens it.
            isSplit && beside?.id != channel.id -> picked = channel
            docked && !archive && onAir?.id == channel.id -> playback.whole()
            else -> playback.channel(channel, channels.itemSnapshotList.items)
        }
    }
    QuickTaps {
        if (places.look == ChannelsLook.TILES) {
            ChannelTiles(channels, places.tiles, rowState, open, { menuFor = it }, star)
        } else {
            Row(Modifier.fillMaxSize()) {
                ChannelRows(channels, places.list, rowState, open, { menuFor = it }, star, Modifier.weight(1f))
                beside?.let { MobileProgramme(it, playback, Modifier.weight(1f)) }
            }
        }
    }
    menuFor?.let { channel ->
        MobileChannelMenu(channel, playback, onProgramme = onProgramme, onDismiss = { menuFor = null })
    }
}

@Composable
private fun NoChannels(channels: LazyPagingItems<ChannelEntity>, query: String) =
    if (channels.loadState.refresh is LoadState.Loading) {
        MobileLoading()
    } else {
        MobileEmpty(emptyText(query), if (query.isBlank()) MobileArt.CHANNELS else MobileArt.SEARCH)
    }

/** Whose programme stands beside the list: the one picked, else the one that plays, else the first. */
private fun LazyPagingItems<ChannelEntity>.beside(picked: ChannelEntity?, onAir: ChannelEntity?): ChannelEntity? =
    picked ?: onAir ?: itemSnapshotList.firstOrNull()

@Composable
private fun ChannelRows(
    channels: LazyPagingItems<ChannelEntity>,
    state: LazyListState,
    look: (ChannelEntity) -> ChannelRowState,
    onOpen: (ChannelEntity) -> Unit,
    onMenu: (ChannelEntity) -> Unit,
    onFavourite: (ChannelEntity) -> Unit,
    modifier: Modifier,
) = MobileList(modifier.fillMaxHeight(), state = state, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
    items(channels.itemCount, key = channels.itemKey { it.id }, contentType = channels.rowType("channel")) { index ->
        val channel = channels[index]
        if (channel == null) {
            // Not read yet, but it takes its place: with a channel hidden the list is read anew and must not move.
            Spacer(Modifier.height(ChannelRowHeight))
            return@items
        }
        MobileChannelRow(channel, look(channel), { onOpen(channel) }, { onMenu(channel) }, onFavourite = { onFavourite(channel) })
    }
}

/** Where the channels stand: among the tiles or in the list, each with a place of its own. */
private class ChannelPlaces(val look: ChannelsLook, val list: LazyListState, val tiles: LazyGridState) {
    private val isTiles get() = look == ChannelsLook.TILES
    val isMoving: Boolean get() = if (isTiles) tiles.isScrollInProgress else list.isScrollInProgress
    val first: Int get() = if (isTiles) tiles.firstVisibleItemIndex else list.firstVisibleItemIndex

    /** The numbers of the channels on screen, null before there are any. */
    fun shown(): IntRange? {
        val at = if (isTiles) tiles.layoutInfo.visibleItemsInfo.map { it.index } else list.layoutInfo.visibleItemsInfo.map { it.index }
        return if (at.isEmpty()) null else at.first()..at.last()
    }

    suspend fun goTo(index: Int) = if (isTiles) tiles.scrollToItem(index) else list.scrollToItem(index)
}

@Composable
private fun emptyText(query: String): String =
    if (query.isBlank()) stringResource(R.string.content_no_channels_here) else stringResource(R.string.content_no_channels_found, query)

/** The channel was changed over the whole screen: the list beside the picture is found at that one. */
@Composable
private fun FollowEffect(playing: Long?, channels: LazyPagingItems<ChannelEntity>, places: ChannelPlaces) = LaunchedEffect(playing, places.look, places.list, places.tiles) {
    val at = channels.itemSnapshotList.indexOfFirst { it != null && it.id == playing }
    val shown = places.shown()
    if (at >= 0 && shown != null && at !in shown) places.goTo((at - 1).coerceAtLeast(0))
}

/** Asks for the programmes of the rows on screen (and a few below), once the list rests, and again every minute. */
@Composable
private fun NowPlayingEffect(vm: LiveViewModel, channels: LazyPagingItems<ChannelEntity>, places: ChannelPlaces, minute: Long) {
    fun visible(): List<ChannelEntity> {
        val shown = places.shown() ?: return emptyList()
        val last = (shown.last + AHEAD).coerceAtMost(channels.itemCount - 1)
        return (shown.first..last).mapNotNull { if (it < channels.itemCount) channels.peek(it) else null }
    }
    LaunchedEffect(places.look, places.list, places.tiles, channels) {
        snapshotFlow { Triple(places.isMoving, places.first, channels.itemCount) }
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
