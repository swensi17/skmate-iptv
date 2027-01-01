@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.mobile.kit.MobileGrid
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.ui.theme.StageColors

@Composable
internal fun Modifier.channelGround(state: ChannelRowState): Modifier = when {
    state.playing -> background(mobileAccent.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
    state.picked -> background(StageColors.Ink.copy(alpha = 0.08f), RoundedCornerShape(4.dp))
    else -> this
}

private const val TILE_RATIO = 16f / 9f

/** A channel among the tiles: its logo large, the name and what is on under it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileChannelTile(channel: ChannelEntity, state: ChannelRowState, onOpen: () -> Unit, onMenu: () -> Unit, onFavourite: () -> Unit) {
    val feel = rememberTouch()
    val twice = {
        feel(if (state.favourite) MobileHaptics.OFF else MobileHaptics.DONE)
        onFavourite()
    }
    Column(
        Modifier.fillMaxWidth().channelGround(state).clip(RoundedCornerShape(4.dp))
            .combinedClickable(onLongClick = onMenu, onDoubleClick = if (ListPrefs.doubleTap) twice else null, onClick = felt(action = onOpen))
            .padding(4.dp),
    ) {
        MobileChannelLogo(channel, Modifier.fillMaxWidth().aspectRatio(TILE_RATIO))
        Column(Modifier.padding(start = 2.dp, top = 6.dp, end = 2.dp)) {
            ChannelName(channel, state, mobileAccent)
            // Its place is kept with nothing known, so the tiles of a row stay level.
            if (ListPrefs.programme) {
                ProgrammeName(state.now?.title.orEmpty(), Modifier.padding(top = 2.dp))
                val share = state.now?.let { programmeShare(it.startMs, it.stopMs, state.nowMs) }
                val line = Modifier.padding(top = 5.dp)
                if (share == null) Spacer(line.height(3.dp)) else MobileProgress(share, line, if (state.playing) mobileAccent else StageColors.Dim)
            }
        }
    }
}

/** The channels as tiles, as many across as their names have room for. */
@Composable
internal fun ChannelTiles(
    channels: LazyPagingItems<ChannelEntity>,
    state: LazyGridState,
    look: (ChannelEntity) -> ChannelRowState,
    onOpen: (ChannelEntity) -> Unit,
    onMenu: (ChannelEntity) -> Unit,
    onFavourite: (ChannelEntity) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val columns = tileColumns(maxWidth.value, LocalDensity.current.fontScale)
    MobileGrid(columns, Modifier.fillMaxSize(), state, PaddingValues(horizontal = 8.dp, vertical = 4.dp), gap = 4.dp, rowGap = 8.dp) {
        items(channels.itemCount, key = channels.itemKey { it.id }) { index ->
            val channel = channels[index]
            // Not read yet, but it takes its place.
            if (channel == null) Spacer(Modifier.fillMaxWidth().height(UnreadTile)) else MobileChannelTile(channel, look(channel), { onOpen(channel) }, { onMenu(channel) }) { onFavourite(channel) }
        }
    }
}

private val UnreadTile = 120.dp
private const val TILE_LEAST = 108f
private const val TILES_FEWEST = 2

internal fun tileColumns(widthDp: Float, fontScale: Float): Int =
    (widthDp / (TILE_LEAST * fontScale.coerceAtLeast(1f))).toInt().coerceAtLeast(TILES_FEWEST)
