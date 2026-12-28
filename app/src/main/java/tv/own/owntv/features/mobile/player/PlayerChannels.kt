@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.rememberSlideMotion
import tv.own.owntv.features.mobile.kit.slidWith
import tv.own.owntv.features.mobile.kit.slidesAway
import tv.own.owntv.features.mobile.live.ChannelRowState
import tv.own.owntv.features.mobile.live.MobileChannelMenu
import tv.own.owntv.features.mobile.live.MobileChannelRow
import tv.own.owntv.features.mobile.live.QuickTaps
import tv.own.owntv.features.mobile.live.rememberFavouriteTap
import tv.own.owntv.features.mobile.live.rememberMinute
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

private const val PANEL_ALPHA = 0.94f
private const val AHEAD = 12

/** The list the playing channel was opened from: "next channel" steps through the same one. */
@Composable
internal fun PlayerChannelList(playback: MobilePlayback, onProgramme: (ChannelEntity) -> Unit, modifier: Modifier = Modifier) {
    val live = playback.models.live
    val channels by live.zapChannels.collectAsStateWithLifecycle()
    val playing by live.previewChannel.collectAsStateWithLifecycle()
    val now by live.nowProgrammes.collectAsStateWithLifecycle()
    val favourites by live.favoriteIds.collectAsStateWithLifecycle()
    val recording by live.recordingChannelIds.collectAsStateWithLifecycle()
    val numbers by live.showChannelNumbers.collectAsStateWithLifecycle()
    val playlists by live.providerNames.collectAsStateWithLifecycle()
    val nowMs = rememberMinute()
    var menuFor by remember { mutableStateOf<ChannelEntity?>(null) }
    val star = rememberFavouriteTap(live)
    val state = rememberLazyListState()
    val at = channels.indexOfFirst { it.id == playing?.id }
    LaunchedEffect(channels.size, at >= 0) { if (at > 0) state.scrollToItem(at - 1) }
    LaunchedEffect(state, channels) {
        snapshotFlow { state.isScrollInProgress to state.firstVisibleItemIndex }.collect { (moving, first) ->
            if (moving || channels.isEmpty()) return@collect
            val last = first + state.layoutInfo.visibleItemsInfo.size + AHEAD
            live.ensureNowPlaying(channels.subList(first.coerceAtMost(channels.size), last.coerceAtMost(channels.size)))
        }
    }
    QuickTaps {
        MobileList(modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            itemsIndexed(channels, key = { _, c -> c.id }) { _, channel ->
                MobileChannelRow(
                    channel,
                    ChannelRowState(
                        now = now[channel.id], nowMs = nowMs, playing = channel.id == playing?.id,
                        favourite = channel.id in favourites, recording = channel.id in recording, number = numbers,
                        playlist = playlists[channel.sourceId],
                    ),
                    onOpen = { playback.channel(channel, channels) },
                    onMenu = { menuFor = channel },
                    onFavourite = { star(channel) },
                )
            }
        }
    }
    menuFor?.let { MobileChannelMenu(it, playback, onProgramme, onDismiss = { menuFor = null }) }
}

/** The same list over a full-screen picture, from its end side; a tap on the picture or a swipe to that side puts it away. */
@Composable
internal fun PlayerChannelPanel(playback: MobilePlayback, onProgramme: (ChannelEntity) -> Unit, onClose: () -> Unit) {
    val title by playback.models.live.zapListTitle.collectAsStateWithLifecycle()
    val motion = rememberSlideMotion(enters = true, onClose)
    BackHandler(onBack = motion::leave)
    Box(
        Modifier.fillMaxSize().slidesAway(motion).clickable(remember { MutableInteractionSource() }, indication = null, onClick = motion::leave),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            Modifier.width(360.dp).fillMaxHeight().slidWith(motion)
                .background(LocalStagePalette.current.page.copy(alpha = PANEL_ALPHA))
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title ?: stringResource(R.string.content_channel_overlay_title), style = MobileType.Heading, color = StageColors.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.common_back), motion::leave)
            }
            PlayerChannelList(playback, onProgramme, Modifier.weight(1f))
        }
    }
}
