package tv.own.owntv.features.movies

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.picks.PickKind
import tv.own.owntv.core.picks.PickRow
import tv.own.owntv.core.picks.Picks
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.components.posterAbout
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.features.title.shownName
import tv.own.owntv.features.title.shownYear
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.stage.rememberAlongRow
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** One title of a row as its poster shows it. */
internal data class PickCard(
    val id: Long,
    val title: String,
    val poster: String?,
    val year: Int?,
    val rating: Double?,
    val progress: Float? = null,
    val watched: Boolean = false,
)

/** A film as the rows show it, with how much of it was watched. */
@Composable
internal fun rememberFilmShelf(vm: MovieViewModel, rows: List<PickRow<MovieEntity>>): PickShelf<MovieEntity> {
    val picks by vm.picks.collectAsStateWithLifecycle()
    val progress by vm.movieProgress.collectAsStateWithLifecycle()
    return remember(vm, rows, picks, progress) {
        vm.pickPlace.hold(rows) { it.id }
        PickShelf(rows, vm.pickPlace) { m ->
            val seen = progress[m.id]
            PickCard(
                m.id, m.shownName, picks.posterOf(m.id, m.posterUrl), m.shownYear, m.rating,
                seen?.takeIf { it.durationMs > 0 }?.let { it.positionMs.toFloat() / it.durationMs },
                seen != null && vm.isMovieCompleted(seen),
            )
        }
    }
}

/** The playlist's own poster, else the one TMDB has. */
internal fun Picks<*>.posterOf(id: Long, own: String?): String? = own?.takeIf { it.isNotBlank() } ?: posters[id]

/** What the remote does on a title of the rows; [onLeft] is ◀ from the first of a row. */
internal class PickKeys<T>(
    val onOpen: (T) -> Unit,
    val onFocus: (T) -> Unit = {},
    val onMenu: ((T) -> Unit)? = null,
    val onLeft: (() -> Boolean)? = null,
)

/**
 * Where the cursor stands in the rows and how far each is scrolled. Kept with the section, so the way back from a
 * film's page or the player ends on the poster it began from.
 */
@Stable
internal class PickPlace {
    val card = FocusRequester()

    /** The cursor was in the rows last, not among the titles under them. */
    var last = true

    private var at by mutableStateOf<Pair<String, Long>?>(null)
    private var rows by mutableStateOf<List<Pair<String, List<Long>>>>(emptyList())
    private val states = HashMap<String, LazyListState>()

    /** The title the cursor comes back to: the one it left, or the first when that is gone. */
    val target: Pair<String, Long>? by derivedStateOf {
        at?.takeIf { (row, id) -> rows.any { it.first == row && id in it.second } }
            ?: rows.firstOrNull()?.let { (row, ids) -> row to ids.first() }
    }

    fun state(row: String): LazyListState = states.getOrPut(row) { LazyListState() }

    fun stand(row: String, item: Long) {
        last = true
        at = row to item
    }

    fun <T> hold(now: List<PickRow<T>>, id: (T) -> Long) {
        rows = now.map { row -> row.key to row.items.map(id) }
    }

    /** The place in the grid of the row the cursor comes back to. */
    fun rowIndex(): Int = rows.indexOfFirst { it.first == target?.first }.coerceAtLeast(0)

    /** False when the rows are not on screen. */
    fun land(): Boolean = last && runCatching { card.requestFocus() }.getOrDefault(false)
}

internal val PickRow<*>.key: String get() = kind.name + genre.orEmpty()

/** How many places of the grid the rows take over the titles: each its own, and the heading of the titles. */
internal fun leadOf(rows: List<PickRow<*>>): Int = if (rows.isEmpty()) 0 else rows.size + 1

@Composable
internal fun PickRow<*>.title(): String = genre ?: stringResource(
    when (kind) {
        PickKind.NOW -> R.string.picks_now
        PickKind.NEW -> R.string.picks_new
        PickKind.ADDED -> R.string.picks_added
        else -> R.string.picks_best
    },
)

/** The size of a poster of the rows and the free edges of the grid they stand in: a row goes on over them. */
internal class PickFrame(val width: Dp, val height: Dp, val start: Dp, val end: Dp)

/** [rows] on screen, the cursor's [place] in them and what one title of them shows. */
internal class PickShelf<T>(val rows: List<PickRow<T>>, val place: PickPlace, val card: (T) -> PickCard)

/** The rows as the first items of a section's grid, and [under] over its own titles. */
internal fun <T> LazyGridScope.pickRows(
    shelf: PickShelf<T>,
    frame: PickFrame,
    under: String,
    keys: PickKeys<T>,
) {
    val rows = shelf.rows
    if (rows.isEmpty()) return
    items(rows.size, key = { rows[it].key }, span = { GridItemSpan(maxLineSpan) }, contentType = { "picks" }) { i ->
        val row = rows[i]
        Column {
            pickHeading(row.title())
            pickLine(row, shelf, frame, keys)
        }
    }
    item(key = "picks-under", span = { GridItemSpan(maxLineSpan) }, contentType = "heading") { pickHeading(under) }
}

@Composable
private fun pickHeading(text: String) = Text(
    text, Modifier.padding(bottom = 14.mpx), style = stageText(HEADING, HEAVY), color = StageColors.Text, maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T> pickLine(
    row: PickRow<T>,
    shelf: PickShelf<T>,
    frame: PickFrame,
    keys: PickKeys<T>,
) {
    val place = shelf.place
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberAlongRow(frame.start, frame.end)) {
        LazyRow(
            Modifier.over(frame.start, frame.end),
            state = place.state(row.key),
            contentPadding = PaddingValues(start = frame.start, end = frame.end),
            horizontalArrangement = Arrangement.spacedBy(GAP.mpx),
        ) {
            itemsIndexed(
                row.items, key = { _, item -> shelf.card(item).id }, contentType = { _, _ -> "pick" },
            ) { i, item ->
                val shown = shelf.card(item)
                // Of all the posters only the two the cursor went between are drawn anew.
                val isTarget by remember(place, row.key, shown.id) {
                    derivedStateOf { place.target == row.key to shown.id }
                }
                StagePoster(
                    title = shown.title,
                    about = posterAbout(shown.year, shown.rating),
                    width = frame.width, height = frame.height,
                    progress = shown.progress, watched = shown.watched,
                    onClick = {
                        place.stand(row.key, shown.id)
                        keys.onOpen(item)
                    },
                    onLongClick = keys.onMenu?.let { menu -> { menu(item) } },
                    modifier = (if (isTarget) Modifier.focusRequester(place.card) else Modifier)
                        .onFocusChanged {
                            if (it.isFocused) {
                                place.stand(row.key, shown.id)
                                keys.onFocus(item)
                            }
                        }
                        .onPreviewKeyEvent { e ->
                            e.type == KeyEventType.KeyDown && when (e.sideKey) {
                                Key.Menu -> keys.onMenu?.invoke(item) != null
                                Key.DirectionLeft -> i == 0 && keys.onLeft?.invoke() == true
                                // Past the last of a short row the cursor would go to another row.
                                Key.DirectionRight -> i == row.items.lastIndex
                                else -> false
                            }
                        },
                ) { VodPosterArt(shown.poster, OwnTVIcon.MOVIES) }
            }
        }
    }
}

/** As wide as the grid with its free edges: the first poster stands on the edge, the others run out under it. */
internal fun Modifier.over(start: Dp, end: Dp): Modifier = layout { measurable, constraints ->
    val before = start.roundToPx()
    val wide = constraints.maxWidth + before + end.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-before, 0) }
}

/**
 * The rows come after the titles and stand over them, out of sight: the cursor among the posters is not moved. While
 * the remote is elsewhere (the side menu) the grid goes up to them.
 */
@Composable
internal fun showPicksWhenFree(rows: List<PickRow<*>>, grid: LazyGridState, place: PickPlace, isFree: () -> Boolean) {
    LaunchedEffect(rows.isNotEmpty(), grid) {
        if (rows.isNotEmpty() && place.last && isFree()) grid.scrollToItem(0)
    }
}

private const val GAP = 26
private const val HEADING = 26
private const val HEAVY = 800
