@file:Suppress("FunctionNaming", "LongParameterList", "MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.vod

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.picks.PickRow
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.posterColumns
import tv.own.owntv.features.mobile.live.CategoryPages
import tv.own.owntv.features.mobile.live.MobileCategories
import tv.own.owntv.features.mobile.live.MobileCategoryList
import tv.own.owntv.features.mobile.live.MobileCategoryStrip
import tv.own.owntv.features.mobile.live.MobileProgress
import tv.own.owntv.features.mobile.live.categoriesWidth
import tv.own.owntv.features.movies.key
import tv.own.owntv.features.movies.leadOf
import tv.own.owntv.features.movies.over
import tv.own.owntv.features.movies.title
import tv.own.owntv.features.shell.components.vodRating
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** One film or show as the grid draws it. */
internal data class PosterCard(
    val title: String,
    val poster: String?,
    val line: String? = null,
    val progress: Float = 0f,
    val favourite: Boolean = false,
)

/** "2014, \u2605 8.4" under a name: what is known of the two, null when nothing is. */
internal fun posterLine(year: Int?, rating: Double?): String? =
    listOfNotNull(year?.toString(), rating?.takeIf { it > 0 }?.let { "\u2605 " + vodRating(it) }).joinToString(", ").ifEmpty { null }

private const val POSTER_RATIO = 2f / 3f

/** A section of posters: its categories (beside the grid on a wide window) and the grid itself. */
@Composable
internal fun <T : Any> MobilePosterSection(
    items: LazyPagingItems<T>,
    categories: MobileCategories,
    onSelect: (LiveKey) -> Unit,
    wide: Boolean,
    empty: String,
    art: MobileArt,
    listKey: Any,
    id: (T) -> Long,
    card: (T) -> PosterCard,
    onOpen: (T) -> Unit,
    onVisible: (List<T>) -> Unit,
    rows: List<PickRow<T>> = emptyList(),
) {
    val grid: @Composable (Modifier) -> Unit = { modifier ->
        CategoryPages(categories, onSelect, modifier) { PosterGrid(items, empty, art, listKey, id, card, onOpen, onVisible, Modifier, rows, stringResource(categories.allLabel)) }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            MobileCategoryList(categories, onSelect, Modifier.width(categoriesWidth))
            grid(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            MobileCategoryStrip(categories, onSelect, Modifier.padding(vertical = 4.dp))
            grid(Modifier.weight(1f))
        }
    }
}

@Composable
private fun <T : Any> PosterGrid(
    items: LazyPagingItems<T>,
    empty: String,
    art: MobileArt,
    listKey: Any,
    id: (T) -> Long,
    card: (T) -> PosterCard,
    onOpen: (T) -> Unit,
    onVisible: (List<T>) -> Unit,
    modifier: Modifier,
    rows: List<PickRow<T>>,
    under: String,
) {
    if (items.itemCount == 0) {
        if (items.loadState.refresh is LoadState.Loading) MobileLoading(modifier) else MobileEmpty(empty, art, modifier)
        return
    }
    val state = remember(listKey) { LazyGridState() }
    val lead by rememberUpdatedState(leadOf(rows))
    upToPicks(state, lead)
    LaunchedEffect(state, items) {
        snapshotFlow { state.isScrollInProgress to state.layoutInfo.visibleItemsInfo.map { it.index - lead } }.collect { (moving, shown) ->
            if (!moving) onVisible(shown.mapNotNull { if (it in 0 until items.itemCount) items.peek(it) else null })
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        // In a low window the poster keeps to one line of its name, or no poster would fit whole.
        val low = maxHeight < LowGrid
        val text = with(LocalDensity.current) { MobileType.Line.lineHeight.toDp() * (if (low) 1 else 2) + (if (low) 0.dp else MobileType.Label.lineHeight.toDp()) }
        val columns = posterColumns(maxWidth.value - SIDES, maxHeight.value - SIDES / 2, text.value + CAPTION_GAP, GAP)
        LazyVerticalGrid(
            GridCells.Fixed(columns), Modifier.fillMaxSize(), state,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(GAP.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            pickStrips(rows, under, id, card, onOpen)
            items(items.itemCount, key = items.itemKey { id(it) }) { index ->
                val item = items[index]
                if (item == null) {
                    // Not read yet, but its row takes its place, so the grid does not move while it is read anew.
                    Column {
                        Spacer(Modifier.fillMaxWidth().aspectRatio(POSTER_RATIO))
                        PosterWords(null, null, isLow = low)
                    }
                    return@items
                }
                MobilePoster(card(item), { onOpen(item) }, isLow = low)
            }
        }
    }
}

/** The rows come after the titles and stand over them: a list still at its top goes up to them. */
@Composable
private fun upToPicks(state: LazyGridState, lead: Int) = LaunchedEffect(state, lead > 0) {
    val atTop = state.firstVisibleItemIndex <= lead && state.firstVisibleItemScrollOffset == 0
    if (lead > 0 && atTop) state.scrollToItem(0)
}

/** The rows of picks over the titles, each running out under the edge of the screen. */
private fun <T> LazyGridScope.pickStrips(
    rows: List<PickRow<T>>,
    under: String,
    id: (T) -> Long,
    card: (T) -> PosterCard,
    onOpen: (T) -> Unit,
) {
    if (rows.isEmpty()) return
    items(rows.size, key = { "pick:" + rows[it].key }, span = { GridItemSpan(maxLineSpan) }, contentType = { "picks" }) { i ->
        val row = rows[i]
        Column {
            StripHeading(row.title())
            MobileStrip(
                Modifier.over(16.dp, 16.dp), contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(GAP.dp),
            ) {
                items(row.items, key = id) { MobilePoster(card(it), { onOpen(it) }, Modifier.width(StripPoster)) }
            }
        }
    }
    item(key = "picks-under", span = { GridItemSpan(maxLineSpan) }, contentType = "heading") { StripHeading(under) }
}

@Composable
private fun StripHeading(text: String) =
    Text(text, Modifier.padding(bottom = 8.dp), style = MobileType.Heading, color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)

private val StripPoster = 116.dp
private val LowGrid = 280.dp
private const val SIDES = 32f
private const val GAP = 12f
private const val CAPTION_GAP = 12f

/** [isLow]: in a low window it keeps to one line of its name. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobilePoster(card: PosterCard, onClick: () -> Unit, modifier: Modifier = Modifier, isLow: Boolean = false) {
    Column(modifier.clip(RoundedCornerShape(4.dp)).combinedClickable(onClick = felt(action = onClick))) {
        Box(Modifier.fillMaxWidth().aspectRatio(POSTER_RATIO)) {
            PosterArt(card.poster, Modifier.fillMaxSize())
            if (card.favourite) {
                OwnTVIcon(OwnTVIcon.FAVORITE, Color.White, Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp), filled = true)
            }
            if (card.progress > 0f) MobileProgress(card.progress, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }
        PosterWords(card.title, card.line, isLow)
    }
}

/**
 * The name and the line under a poster. They take the same room however short the name is and whether there is a line:
 * a row as high as the cards in sight grew and shrank as it was scrolled, and all that is under it jumped.
 */
@Composable
private fun PosterWords(title: String?, line: String?, isLow: Boolean) {
    val lines = if (isLow) 1 else 2
    Text(
        title.orEmpty(), style = MobileType.Line, color = StageColors.Text, minLines = lines, maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
    )
    if (isLow) return
    Text(
        line.orEmpty(), style = MobileType.Label, color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(2.dp),
    )
}

/** A poster, over a sign that shows while (or when) there is no picture: the name stands beside it anyway. */
@Composable
internal fun PosterArt(url: String?, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(StageColors.Ink.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
        OwnTVIcon(OwnTVIcon.MOVIES, StageColors.Dim, Modifier.size(32.dp))
        if (!url.isNullOrBlank()) AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
