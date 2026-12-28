package tv.own.owntv.features.movies

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveCategoryEntry
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.shell.TvBoxNav
import tv.own.owntv.features.shell.components.VodHeader
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.components.vodCount
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.ListGrid
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.theme.mpx

/** The groups of an M3U playlist: a picture from the group itself, its name and how many films it holds. */
@Suppress("FunctionNaming", "LongParameterList")
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VodFolders(
    page: FolderPage,
    contentFocus: MutableState<Boolean>,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val at = page.tiles.indexOfFirst { it.item.key == page.current }.coerceAtLeast(0)
    val grid = rememberLazyGridState(at)
    val tileFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    fun focusTile(): Boolean {
        scope.launch {
            if (grid.layoutInfo.visibleItemsInfo.none { it.index == at }) grid.scrollToItem(at)
            withFrameNanos { }
            runCatching { tileFocus.requestFocus() }
        }
        return true
    }
    DisposableEffect(onEntryHook, at) {
        onEntryHook?.invoke { focusTile() }
        onDispose { onEntryHook?.invoke(null) }
    }
    // Back from the titles, or the folders read while the remote was already here: it goes on from the tile.
    val hadFocus = remember { contentFocus.value }
    LaunchedEffect(Unit) { if (hadFocus) focusTile() }
    LaunchedEffect(restoreFocus) {
        if (!restoreFocus) return@LaunchedEffect
        focusTile()
        onRestored()
    }
    val hasFocus = Modifier.onFocusChanged {
        contentFocus.value = it.hasFocus
        if (it.hasFocus) onChildFocused()
    }
    BoxWithConstraints(modifier.fillMaxSize().then(hasFocus)) {
        val screenW = maxWidth
        fun fx(px: Int) = screenW * (px / DESIGN_W)
        val total = page.tiles.firstOrNull { it.item.key == LiveKey.All }?.count ?: 0
        VodHeader(
            section = stringResource(R.string.common_nav_movies),
            category = stringResource(R.string.content_category_all_movies),
            count = vodCount(false, total),
            showChevron = false,
            modifier = Modifier.padding(start = fx(EDGE_L), top = if (TvBoxNav) TOP_TV_BOX.mpx else TOP.mpx)
                .width(fx(HEADER_W)),
        )
        val tileW = (screenW - fx(EDGE_L) - fx(EDGE_R) - GAP.mpx * (PER_ROW - 1)) / PER_ROW
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
            ListGrid(
                state = grid,
                columns = GridCells.Fixed(PER_ROW),
                horizontalArrangement = Arrangement.spacedBy(GAP.mpx),
                verticalArrangement = Arrangement.spacedBy(ROW_GAP.mpx),
                contentPadding = PaddingValues(fx(EDGE_L), RING.mpx, fx(EDGE_R), ListFoot),
                modifier = Modifier.padding(top = GRID_TOP.mpx).fillMaxSize(),
            ) {
                itemsIndexed(
                    page.tiles, key = { _, t -> t.item.key.toString() }, contentType = { _, _ -> "folder" },
                ) { i, tile ->
                    FolderTile(tile, page, tileW, if (i == at) Modifier.focusRequester(tileFocus) else Modifier)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun FolderTile(tile: LiveCategoryEntry, page: FolderPage, width: Dp, modifier: Modifier) {
    val cover = (tile.item.key as? LiveKey.Folder)?.let { page.covers[it.id] }
    StagePoster(
        title = tile.label,
        line = tile.count?.let { vodCount(false, it) }.orEmpty(),
        width = width,
        height = width * TILE_RATIO,
        onClick = { page.open(tile.item.key) },
        modifier = modifier,
    ) {
        VodPosterArt(cover, tile.icon ?: OwnTVIcon.FOLDER)
        // A folder with a film's picture on it still reads as a folder.
        if (cover != null) {
            Box(
                Modifier.align(Alignment.TopStart).padding(8.mpx).size(BADGE.mpx)
                    .background(Color.Black.copy(alpha = BADGE_SHADE), RoundedCornerShape(8.mpx)),
                contentAlignment = Alignment.Center,
            ) { OwnTVIcon(OwnTVIcon.FOLDER, Color.White, Modifier.size(BADGE_ICON.mpx)) }
        }
    }
}

/** The design is 1920 wide; the edges are those of the films' toolbar and grid. */
private const val DESIGN_W = 1920f
private const val EDGE_L = 84
private const val EDGE_R = 64
private const val HEADER_W = 900
private const val TOP = 52
private const val TOP_TV_BOX = 28
private const val GRID_TOP = 112
private const val RING = 14

/** Six to a row, as the posters; lower than a poster, so two whole rows with their names stand on the screen. */
private const val PER_ROW = 6
private const val TILE_RATIO = 1.25f
private const val GAP = 26
private const val ROW_GAP = 30
private const val BADGE = 40
private const val BADGE_ICON = 22
private const val BADGE_SHADE = 0.75f
