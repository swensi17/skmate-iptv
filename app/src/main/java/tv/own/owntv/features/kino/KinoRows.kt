@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.kino

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.core.kino.KinoTiles
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.components.posterAbout
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.features.title.Pointer
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.focusMarquee
import tv.own.owntv.ui.components.marqueeOverflow
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.wholePart
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** What OK does on the cards of the hall; the key is the card's own, for the way back to it. */
internal class KinoKeys(
    val place: KinoPlace,
    val onFilm: (KinoItem) -> Unit,
    val onTile: (KinoTile, String) -> Unit,
    val onGoing: (KinoGoing) -> Unit,
)

/** The free edges of the page: the rows go on over them. */
internal class KinoEdges(val start: Dp, val end: Dp)

internal const val GOING = "going"

/** The rows of the first page, what is being watched over them. */
internal fun LazyListScope.kinoRows(going: List<KinoGoing>, rows: List<KinoRow>, keys: KinoKeys, edges: KinoEdges) {
    if (going.isNotEmpty()) {
        item(key = GOING, contentType = KinoLook.WIDE) {
            kinoStrip(GOING, stringResource(R.string.search_continue), going, keys.place, edges, { it.item.key }) { left, card ->
                KinoCard(left.item, KinoLook.WIDE, card, progress = left.share.takeIf { it > 0 }) { keys.onGoing(left) }
            }
        }
    }
    rows.forEachIndexed { at, row ->
        item(key = row.key, contentType = row.look) {
            val name = row.named()
            val isFirst = at == 0 && going.isEmpty()
            when (row) {
                is KinoFilms -> kinoStrip(row.key, name, row.items, keys.place, edges, { it.key }, isFirst) { film, card ->
                    if (row.look == KinoLook.TOP) {
                        TopCard(row.items.indexOf(film) + 1, film, card) { keys.onFilm(film) }
                    } else {
                        KinoCard(film, row.look, card) { keys.onFilm(film) }
                    }
                }
                is KinoTiles -> kinoStrip(row.key, name, row.tiles, keys.place, edges, { it.id }, isFirst) { tile, card ->
                    TileCard(tile, row.look, card) { keys.onTile(tile, "${row.key}|${tile.id}") }
                }
            }
        }
    }
}

/** One row under its heading. [card] gets the modifier that makes it known to the cursor. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T> kinoStrip(
    id: String,
    name: String,
    items: List<T>,
    place: KinoPlace,
    edges: KinoEdges,
    key: (T) -> String,
    isFirst: Boolean = true,
    card: @Composable (T, Modifier) -> Unit,
) = Column {
    // The heading and the cards are parts of their own: the cards stay in sight when only the heading is cut.
    Text(
        name, Modifier.wholePart().padding(start = edges.start, end = edges.end).height(HEADING_TALL.mpx), style = stageText(HEADING, BOLD),
        color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    val head = items.firstOrNull()?.let(key)
    LaunchedEffect(head) { place.begun(id, head) }
    val density = LocalDensity.current
    val side = remember(edges, density) { with(density) { AlongRow(edges.start.toPx(), edges.end.toPx()) } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides side) {
        LazyRow(
            Modifier.wholePart(),
            state = place.strip(id),
            contentPadding = PaddingValues(start = edges.start, end = edges.end, top = UNDER_HEADING.mpx),
            horizontalArrangement = Arrangement.spacedBy(GAP.mpx),
        ) {
            itemsIndexed(items, key = { _, item -> key(item) }) { i, item ->
                val known = Modifier.known("$id|${key(item)}", place, isFirst && i == 0).onPreviewKeyEvent { e ->
                    // Past the last card the cursor would go to another row.
                    e.type == KeyEventType.KeyDown && e.sideKey == Key.DirectionRight && i == items.lastIndex
                }
                card(item, known)
            }
        }
    }
}

/** The cursor comes back to this card when it was on it; it lies over its neighbours then, its frame whole. */
@Composable
internal fun Modifier.known(key: String, place: KinoPlace, isFirst: Boolean): Modifier {
    var isHeld by remember { mutableStateOf(false) }
    // Of all the cards only the two the cursor went between are drawn anew.
    val isTarget by remember(key, place) { derivedStateOf { place.at == key } }
    val asked = when {
        isTarget -> Modifier.focusRequester(place.card)
        isFirst -> Modifier.focusRequester(place.first)
        else -> Modifier
    }
    return zIndex(if (isHeld) 1f else 0f).then(asked).onFocusChanged {
        if (isHeld != it.hasFocus) android.util.Log.w("KNLOG", "card $key focus=${it.hasFocus} top=${place.list.firstVisibleItemIndex}", if (it.hasFocus) Throwable() else null)
        isHeld = it.hasFocus
        if (it.hasFocus) {
            place.at = key
            place.held = key
        } else if (place.held == key) {
            place.held = null
        }
    }.then(this)
}

/** Keeps the card inside the free edges of the row. */
@OptIn(ExperimentalFoundationApi::class)
private class AlongRow(private val before: Float, private val after: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val leading = offset - before
        val trailing = offset + size - (containerSize - after)
        return when {
            leading >= 0f && trailing <= 0f -> 0f
            leading < 0f || size > containerSize - before - after -> leading
            else -> trailing
        }
    }
}

/** The row the cursor is in stands at the top with its heading, [over] its cards; still under a pointer. */
@OptIn(ExperimentalFoundationApi::class)
internal class RowOnTop(private val over: Float, private val pointer: Pointer) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (pointer.isOn) 0f else offset - over
}

/**
 * The room under the last row: the list ends with a row on top, not with one cut and so not drawn. The last rows that
 * fit together stand under [lead]; [rows] are the heights of those in sight, the last row of the list the last of them.
 */
internal fun footUnder(rows: List<Float>, gap: Float, lead: Float, window: Float, least: Float): Float {
    val room = window - lead - least
    var tall = 0f
    for (row in rows.asReversed()) {
        val more = if (tall > 0f) tall + gap + row else row
        if (more > room) break
        tall = more
    }
    return if (tall > 0f) window - lead - tall else least
}

/** A film: a poster, a still, or a large still with the name over it. */
@Composable
internal fun KinoCard(
    film: KinoItem,
    look: KinoLook,
    modifier: Modifier,
    width: Dp = WIDTH.mpx,
    progress: Float? = null,
    onClick: () -> Unit,
) {
    val about = posterAbout(film.year.takeIf { it > 0 }, film.mark)
    when (look) {
        KinoLook.BIG -> StageSurface(
            onClick, StageRadii.Poster, modifier.size(BIG_WIDE.mpx, BIG_TALL.mpx), StageFocus.POSTER,
        ) { focused ->
            Box(Modifier.matchParentSize().clip(RoundedCornerShape(StageRadii.Poster))) {
                kinoStillArt(film.still("w1280") ?: film.poster) {
                    Words(film.name, focused) {
                        about?.let { Text(it, style = stageText(SUB, MEDIUM), color = Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        KinoLook.WIDE -> StagePoster(
            film.name, onClick, WIDE.mpx, WIDE_TALL.mpx, modifier, about = about, progress = progress,
        ) { VodPosterArt(film.still() ?: film.poster, OwnTVIcon.MOVIES) }
        else -> StagePoster(film.name, onClick, width, width * TALL, modifier, about = about, progress = progress) {
            VodPosterArt(film.poster, OwnTVIcon.MOVIES)
        }
    }
}

/** A name over the foot of a picture, on its shade. */
@Composable
private fun BoxScope.Words(name: String, isHeld: Boolean, under: @Composable () -> Unit = {}) = Column(
    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(KinoShade)
        .padding(start = 21.mpx, end = 21.mpx, top = 72.mpx, bottom = 18.mpx),
) {
    Text(
        name, Modifier.focusMarquee(isHeld), style = stageText(OVER, BOLD), color = Color.White, maxLines = 1,
        overflow = marqueeOverflow(isHeld),
    )
    under()
}

/** One of the ten: its place stands behind the poster. */
@Composable
private fun TopCard(number: Int, film: KinoItem, modifier: Modifier, onClick: () -> Unit) =
    Box(Modifier.width((NUMBER_WIDE + WIDTH).mpx)) {
        KinoPlaceNumber(number, NUMBER_WIDE.mpx, NUMBER.mpx, Modifier.height((WIDTH * TALL).mpx))
        KinoCard(film, KinoLook.TOP, modifier.padding(start = NUMBER_WIDE.mpx), onClick = onClick)
    }

/** The same size whatever the size of the text is: it is a picture more than a word. */
@Composable
internal fun KinoPlaceNumber(number: Int, width: Dp, tall: Dp, modifier: Modifier) = Box(modifier.width(width), Alignment.BottomEnd) {
    // Two figures share the room of one.
    val size = with(LocalDensity.current) { (if (number >= TWO_FIGURES) tall * PAIR else tall).toSp() }
    Text(
        number.toString(), color = StageColors.Text, maxLines = 1, softWrap = false, textAlign = TextAlign.End,
        overflow = TextOverflow.Visible, style = stageText(NAME, HEAVY).copy(fontSize = size, lineHeight = 1.em, letterSpacing = (-0.08).em),
    )
}

/** A studio's mark, a collection's still with its name, or its three best films. */
@Composable
private fun TileCard(tile: KinoTile, look: KinoLook, modifier: Modifier, onClick: () -> Unit) {
    val r = StageRadii.Poster
    when (look) {
        KinoLook.STUDIO -> StageSurface(
            onClick, r, modifier.size(STUDIO_WIDE.mpx, STUDIO_TALL.mpx), StageFocus.POSTER,
        ) { focused ->
            kinoStudioArt(tile, STUDIO_WIDE.mpx, r) {
                Text(
                    tile.name, Modifier.padding(horizontal = 12.mpx).focusMarquee(focused), style = stageText(OVER, BOLD),
                    color = Color.White, maxLines = 1, overflow = marqueeOverflow(focused),
                )
            }
        }
        KinoLook.FAN -> FanCard(tile, modifier, onClick)
        else -> StageSurface(
            onClick, r, modifier.size(TILE_WIDE.mpx, TILE_TALL.mpx), StageFocus.POSTER,
        ) { focused ->
            Box(Modifier.matchParentSize().clip(RoundedCornerShape(r))) {
                kinoStillArt(tile.pic) { Words(tile.name, focused) }
            }
        }
    }
}

@Composable
private fun FanCard(tile: KinoTile, modifier: Modifier, onClick: () -> Unit) {
    var isHeld by remember { mutableStateOf(false) }
    Column(Modifier.width(FAN_WIDE.mpx).padding(top = FAN_OVER.mpx)) {
        StageSurface(
            onClick, StageRadii.Poster, modifier.size(FAN_WIDE.mpx, FAN_TALL.mpx).onFocusChanged { isHeld = it.hasFocus },
            StageFocus.POSTER,
        ) { Box(Modifier.fillMaxSize()) { kinoFanArt(tile.fan, FAN_WIDE.mpx, StageRadii.Poster) } }
        Text(
            tile.name, Modifier.padding(top = 14.mpx).focusMarquee(isHeld), style = stageText(NAME, if (isHeld) BOLD else MEDIUM),
            color = if (isHeld) StageColors.Text else StageColors.Muted, maxLines = 1, overflow = marqueeOverflow(isHeld),
        )
        Text(tile.said(), style = stageText(SUB, REGULAR), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val Quiet = Color.White.copy(alpha = 0.8f)

/** What stands over the cards of a row: its heading and the room for the frame of the focused one. */
internal val RowHead: Dp get() = (HEADING_TALL + UNDER_HEADING).mpx

/** A poster of the hall: 196 by 294 on the design's 1920. */
internal const val WIDTH = 196
internal const val TALL = 1.5f
internal const val GAP = 20
private const val HEADING = 30
private const val HEADING_TALL = 42
private const val UNDER_HEADING = 18
private const val BIG_WIDE = 600
private const val BIG_TALL = 338
private const val WIDE = 396
private const val WIDE_TALL = 223
private const val NUMBER_WIDE = 108
private const val NUMBER = 190
private const val PAIR = 0.62f
private const val TWO_FIGURES = 10
private const val STUDIO_WIDE = 236
private const val STUDIO_TALL = 130
private const val TILE_WIDE = 334
private const val TILE_TALL = 188
private const val FAN_WIDE = 336
private const val FAN_TALL = 222

/** How far the front poster of a fan stands out over its card. */
private const val FAN_OVER = 16
private const val OVER = 26
private const val NAME = 17
private const val SUB = 15
private const val REGULAR = 400
private const val MEDIUM = 600
private const val BOLD = 700
private const val HEAVY = 800
