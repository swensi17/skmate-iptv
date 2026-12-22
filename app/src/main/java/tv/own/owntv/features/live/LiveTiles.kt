package tv.own.owntv.features.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.paging.compose.LazyPagingItems
import androidx.tv.material3.Text
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.focusMarquee
import tv.own.owntv.ui.components.marqueeOverflow
import tv.own.owntv.ui.components.peekRow
import tv.own.owntv.ui.components.rowAt
import tv.own.owntv.ui.stage.StageProgress
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/** What the channels screen hands the tiles: the list's state, the channels and what each tile shows. */
internal class TileSet(
    val items: LazyPagingItems<ChannelEntity>,
    val columns: Int,
    val tileHeight: Dp,
    val programmes: Map<Long, XtEpgEntry>,
    val showNumber: Boolean,
    val perCategoryNumbers: Boolean,
    val playingId: Long?,
    val favoriteIds: Set<Long>,
)

/** The keys and clicks a tile answers, put together by the channels screen from the rules its rows follow. */
internal class TileActions(
    val modifierFor: (Int, ChannelEntity) -> Modifier,
    val onFocus: (ChannelEntity) -> Unit,
    val onClick: (ChannelEntity) -> Unit,
    val onLongClick: (ChannelEntity) -> Unit,
    /** ◀ on the first tile of a row: the categories. True when it was used. */
    val onLeftEdge: () -> Boolean,
    /** ▶ on the last tile of a row: the programme beside. True when it was used. */
    val onRightEdge: (ChannelEntity) -> Boolean,
)

/**
 * The channels as tiles: [TileSet.columns] across, each row of tiles one item of the list, so the usual
 * focus search carries ▲ ▼ ◀ ▶ from tile to tile and scrolls to the one it lands on.
 */
@Composable
internal fun LiveTileGrid(state: LazyListState, set: TileSet, actions: TileActions, modifier: Modifier = Modifier) {
    val cols = set.columns
    val rowCount = (set.items.itemCount + cols - 1) / cols
    LazyColumn(
        state = state,
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(TILE_GAP.mpx),
    ) {
        items(
            count = rowCount,
            key = { r -> set.items.peekRow(r * cols)?.id ?: -(r + 1L) },
            contentType = { "tiles" },
        ) { r ->
            Row(Modifier.fillMaxWidth().height(set.tileHeight), horizontalArrangement = Arrangement.spacedBy(TILE_GAP.mpx)) {
                for (c in 0 until cols) {
                    val index = r * cols + c
                    val channel = set.items.rowAt(index)
                    if (channel == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        ChannelTile(channel, index, c, cols, set, actions, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelTile(
    channel: ChannelEntity,
    index: Int,
    column: Int,
    columns: Int,
    set: TileSet,
    actions: TileActions,
    modifier: Modifier,
) {
    val shown = if (set.perCategoryNumbers) index + 1 else channel.number
    val now = set.programmes[channel.id]
    val playing = set.playingId == channel.id
    val keys = Modifier.onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when {
            e.key == Key.DirectionLeft && column == 0 -> actions.onLeftEdge()
            e.key == Key.DirectionRight && (column == columns - 1 || index == set.items.itemCount - 1) -> actions.onRightEdge(channel)
            else -> false
        }
    }
    StageSurface(
        onClick = { actions.onClick(channel) },
        onLongClick = { actions.onLongClick(channel) },
        radius = StageRadii.Row,
        focusStyle = tv.own.owntv.ui.stage.StageFocus.FX,
        pill = false,
        contentAlignment = Alignment.TopStart,
        modifier = modifier.fillMaxSize().then(actions.modifierFor(index, channel)).then(keys)
            .onFocusChanged { if (it.hasFocus) actions.onFocus(channel) },
    ) { focused ->
        Column(Modifier.fillMaxSize().padding(TILE_PAD.mpx), verticalArrangement = Arrangement.spacedBy(TILE_INNER.mpx)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(StageRadii.Plate))) {
                    ChannelLogoTile(logoUrl = channel.displayLogoUrl, modifier = Modifier.fillMaxSize(), fill = StageColors.ControlFill) {
                        OwnTVIcon(OwnTVIcon.LIVE_TV, tint = StageColors.Dim, modifier = Modifier.align(Alignment.Center).size(TILE_PLACEHOLDER.mpx))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(TILE_INNER.mpx), verticalAlignment = Alignment.CenterVertically) {
                if (set.showNumber && shown != null) {
                    Text(
                        shown.toString(), style = stageText(TILE_NUMBER_TEXT, 600), color = StageColors.Dim,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Text(
                    channel.name, style = stageText(TILE_NAME_TEXT, 700),
                    color = if (focused) StageColors.FxText else StageColors.Text,
                    maxLines = 1, overflow = marqueeOverflow(focused),
                    modifier = Modifier.weight(1f).focusMarquee(focused),
                )
                if (playing) {
                    tv.own.owntv.ui.components.PlayingMark(Modifier, tint = tv.own.owntv.ui.theme.liveAccent)
                } else if (channel.id in set.favoriteIds) {
                    OwnTVIcon(OwnTVIcon.FAVORITE, stageAccent.accent, Modifier.size(TILE_ICON.mpx), filled = true)
                }
            }
            if (now != null) StageProgress(progressOf(now), Modifier.fillMaxWidth(), flat = true)
        }
    }
}

private const val TILE_GAP = 10
private const val TILE_PAD = 12
private const val TILE_INNER = 8
private const val TILE_NAME_TEXT = 20
private const val TILE_NUMBER_TEXT = 18
private const val TILE_ICON = 20
private const val TILE_PLACEHOLDER = 48
