@file:Suppress("FunctionNaming", "LongParameterList", "MatchingDeclarationName")

package tv.own.owntv.features.mobile.kino

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoTiles
import tv.own.owntv.features.kino.ALL_CLIPS
import tv.own.owntv.features.kino.KinoViewModel
import tv.own.owntv.features.kino.named
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileGrid
import tv.own.owntv.features.mobile.kit.MobileStrip

/** The row shown in the light look and how far each of them is scrolled. It outlives a turn of the phone. */
@Stable
internal class PhoneShelf(picked: String? = null) {
    /** Null: none was picked yet, and it is the first one whatever it is. */
    var picked by mutableStateOf(picked)
        private set
    private val grids = HashMap<String, LazyGridState>()

    fun pick(key: String) {
        picked = key
    }

    /** The one of [keys] to show: the picked one, the first when it is gone. */
    fun of(keys: List<String>): String? = picked?.takeIf { it in keys } ?: keys.firstOrNull()

    fun grid(key: String): LazyGridState = grids.getOrPut(key) { LazyGridState() }

    companion object {
        private const val PARTS = 3
        val Saver = listSaver<PhoneShelf, Any>(
            save = { shelf ->
                buildList {
                    add(shelf.picked.orEmpty())
                    shelf.grids.forEach { (key, grid) ->
                        add(key)
                        add(grid.firstVisibleItemIndex)
                        add(grid.firstVisibleItemScrollOffset)
                    }
                }
            },
            restore = { saved ->
                PhoneShelf((saved.first() as String).ifEmpty { null }).apply {
                    saved.drop(1).chunked(PARTS).forEach { (key, index, offset) ->
                        grids[key as String] = LazyGridState(index as Int, offset as Int)
                    }
                }
            },
        )
    }
}

@Composable
internal fun rememberPhoneShelf(): PhoneShelf = rememberSaveable(saver = PhoneShelf.Saver) { PhoneShelf() }

/** What is opened from the grid. */
@Immutable
internal class ShelfActions(
    val onFilm: (KinoItem) -> Unit,
    val onGoing: (KinoGoing) -> Unit,
    val onPick: (KinoPick) -> Unit,
)

/** The hall in the light look: the names of the same rows in one strip, and the cards of one of them under it. */
@Composable
internal fun PhoneGrid(
    vm: KinoViewModel,
    rows: List<KinoRow>,
    shelf: PhoneShelf,
    onFilm: (KinoItem) -> Unit,
    onGoing: (KinoGoing) -> Unit,
) {
    val going by vm.going.collectAsStateWithLifecycle()
    ShelfGrid(rows, going, shelf, ShelfActions(onFilm, onGoing, vm::choose))
}

@Composable
internal fun ShelfGrid(rows: List<KinoRow>, going: List<KinoGoing>, shelf: PhoneShelf, actions: ShelfActions) {
    val isGoing = going.isNotEmpty()
    val keys = remember(rows, isGoing) { listOfNotNull(GOING.takeIf { isGoing }) + rows.map { it.key } }
    val shown = shelf.of(keys) ?: return
    val grid = shelf.grid(shown)
    // Read further, the row stays the one shown when another comes in before it. Waited for aside: asked in here, the
    // start and the end of each scroll drew every card in sight anew.
    LaunchedEffect(shown, grid) {
        snapshotFlow { grid.isScrollInProgress }.first { it }
        shelf.pick(shown)
    }
    val act by rememberUpdatedState(actions)
    val opens = remember(shown, shelf) {
        ShelfActions(
            onFilm = { shelf.pick(shown); act.onFilm(it) },
            onGoing = { shelf.pick(shown); act.onGoing(it) },
            onPick = { shelf.pick(shown); act.onPick(it) },
        )
    }
    Column(Modifier.fillMaxSize()) {
        ShelfNames(keys, rows, keys.indexOf(shown)) { shelf.pick(it) }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val row = rows.firstOrNull { it.key == shown }
            val columns = when {
                row is KinoTiles -> if (maxWidth < TabletFrom) TILES else TILES_WIDE
                row == null || row.look == KinoLook.WIDE -> clipsAcross(maxWidth)
                else -> postersAcross(maxWidth, maxHeight)
            }
            val card = (maxWidth - Edge * 2 - Gap * (columns - 1)) / columns
            MobileGrid(columns, Modifier.fillMaxSize(), grid, PaddingValues(Edge, 8.dp, Edge, Edge), Gap, Edge) {
                if (row == null) goingCards(going, opens) else shelfCards(row, card, opens)
            }
        }
    }
}

/** The names of the rows. From the cards and from the search a keyboard comes to the chosen one. */
@Composable
private fun ShelfNames(keys: List<String>, rows: List<KinoRow>, chosen: Int, onPick: (String) -> Unit) {
    val strip = rememberLazyListState(chosen)
    val here = remember { FocusRequester() }
    LaunchedEffect(chosen) { strip.showWhole(chosen) }
    val names = remember(rows) { rows.associateBy { it.key } }
    MobileStrip(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .focusProperties { onEnter = { runCatching { here.requestFocus() } } }.focusGroup(),
        strip, PaddingValues(horizontal = Edge), Arrangement.spacedBy(8.dp),
    ) {
        items(keys.size, key = { keys[it] }) { i ->
            val name = names[keys[i]]?.named() ?: stringResource(R.string.search_continue)
            val focus = if (i == chosen) Modifier.focusRequester(here) else Modifier
            MobileChip(name, i == chosen, { onPick(keys[i]) }, focus)
        }
    }
}

/** A name cut by the edge comes in whole; one that is in sight stays where it was touched. */
private suspend fun LazyListState.showWhole(index: Int) {
    val name = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    val end = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val isWhole = name != null && name.offset >= 0 && name.offset + name.size <= end
    if (layoutInfo.visibleItemsInfo.isNotEmpty() && !isWhole) scrollToItem(index)
}

private fun LazyGridScope.goingCards(going: List<KinoGoing>, actions: ShelfActions) =
    items(going, key = { it.item.key }, contentType = { KinoLook.WIDE }) {
        WideCard(it.item, Modifier, progress = it.share.takeIf { share -> share > 0 }) { actions.onGoing(it) }
    }

private fun LazyGridScope.shelfCards(row: KinoRow, wide: Dp, actions: ShelfActions) = when (row) {
    is KinoTiles -> items(row.tiles, key = { it.id }, contentType = { row.look }) { tile ->
        TileCard(tile, row.look, wide) { actions.onPick(tile.asPick()) }
    }
    is KinoFilms -> filmCards(row, actions)
}

private fun LazyGridScope.filmCards(row: KinoFilms, actions: ShelfActions) {
    val isWide = row.look == KinoLook.WIDE
    items(row.items, key = { it.key }, contentType = { if (isWide) KinoLook.WIDE else KinoLook.POSTER }) { film ->
        val open = { actions.onFilm(film) }
        if (isWide) WideCard(film, Modifier, onClick = open) else PhonePoster(film, Modifier, open)
    }
    val tube = row.tube?.takeIf { row.hasMore } ?: return
    item(key = ALL_CLIPS) {
        val shape = if (isWide) STILL_SHAPE else POSTER_SHAPE
        AllClips(tube, Modifier.fillMaxWidth().aspectRatio(shape)) { actions.onPick(tube.asPick()) }
    }
}

private const val TILES = 2
private const val TILES_WIDE = 4
private val TabletFrom = 600.dp
private const val STILL_SHAPE = 16f / 9f
private const val POSTER_SHAPE = 2f / 3f
