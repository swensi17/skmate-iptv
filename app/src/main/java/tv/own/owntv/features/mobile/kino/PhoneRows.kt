@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.mobile.kino

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.core.kino.KinoTiles
import tv.own.owntv.core.kino.KinoTube
import tv.own.owntv.features.kino.ALL_CLIPS
import tv.own.owntv.features.kino.ClipTime
import tv.own.owntv.features.kino.KinoPlace
import tv.own.owntv.features.kino.KinoViewModel
import tv.own.owntv.features.kino.PlaceLook
import tv.own.owntv.features.kino.clipDate
import tv.own.owntv.features.kino.firstCard
import tv.own.owntv.features.kino.kinoClipsArt
import tv.own.owntv.features.kino.kinoFanArt
import tv.own.owntv.features.kino.kinoPlace
import tv.own.owntv.features.kino.kinoStillArt
import tv.own.owntv.features.kino.kinoStudioArt
import tv.own.owntv.features.kino.named
import tv.own.owntv.features.kino.said
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.live.MobileProgress
import tv.own.owntv.features.mobile.vod.MobilePoster
import tv.own.owntv.features.mobile.vod.PosterArt
import tv.own.owntv.features.mobile.vod.PosterCard
import tv.own.owntv.features.mobile.vod.posterLine
import tv.own.owntv.ui.theme.StageColors

internal const val GOING = "going"

internal fun KinoTube.asPick() = KinoPick(tube = id)

internal fun KinoTile.asPick() = if (isStudio) KinoPick(studio = id) else KinoPick(set = id)

/** The rows of the hall on a phone, what is being watched over them. */
@Composable
internal fun PhoneRows(vm: KinoViewModel, rows: List<KinoRow>, onFilm: (KinoItem) -> Unit, onGoing: (KinoGoing) -> Unit) {
    val going by vm.going.collectAsStateWithLifecycle()
    val place = vm.place
    val head = if (going.isNotEmpty()) GOING else rows.firstOrNull()?.key
    LaunchedEffect(head) { place.headed(head) }
    val onTube = { tube: KinoTube -> vm.choose(tube.asPick()) }
    val onTile = { tile: KinoTile -> vm.choose(tile.asPick()) }
    MobileList(Modifier.fillMaxSize(), place.hall.shown(), PaddingValues(top = 4.dp, bottom = 24.dp)) {
        if (going.isNotEmpty()) {
            item(key = GOING, contentType = KinoLook.WIDE) {
                Strip(GOING, stringResource(R.string.search_continue), place, going.first().item.key) {
                    items(going, key = { it.item.key }) { WideCard(it.item, progress = it.share.takeIf { share -> share > 0 }) { onGoing(it) } }
                }
            }
        }
        items(rows, key = { it.key }, contentType = { it.look }) { row ->
            Strip(row.key, row.named(), place, row.firstCard()) {
                when (row) {
                    is KinoFilms -> {
                        itemsIndexed(row.items, key = { _, film -> film.key }) { i, film ->
                            FilmCard(film, row.look, i + 1) { onFilm(film) }
                        }
                        row.tube?.takeIf { row.hasMore }?.let { tube ->
                            item(key = ALL_CLIPS) {
                                AllClips(tube, Modifier.size(Wide, WideTall)) { onTube(tube) }
                            }
                        }
                    }
                    is KinoTiles -> items(row.tiles, key = { it.id }) { TileCard(it, row.look) { onTile(it) } }
                }
            }
        }
    }
}

@Composable
private fun Strip(
    id: String,
    name: String,
    place: KinoPlace,
    head: String?,
    cards: LazyListScope.() -> Unit,
) = Column(Modifier.padding(top = 16.dp)) {
    LaunchedEffect(head) { place.begun(id, head) }
    Text(
        name, Modifier.padding(horizontal = Edge), style = MobileType.Heading, color = StageColors.Text, maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    MobileStrip(
        state = place.strip(id), contentPadding = PaddingValues(start = Edge, end = Edge, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(Gap), content = cards,
    )
}

@Composable
internal fun PhonePoster(film: KinoItem, modifier: Modifier, onClick: () -> Unit) = MobilePoster(
    PosterCard(film.name, film.poster, posterLine(film.year.takeIf { it > 0 }, film.mark)), onClick, modifier,
)

@Composable
private fun FilmCard(film: KinoItem, look: KinoLook, number: Int, onClick: () -> Unit) = when (look) {
    KinoLook.TOP -> Box(Modifier.width(PhonePlace.room(number) + PosterWide).kinoPlace(number, PhonePlace)) {
        PhonePoster(film, Modifier.padding(start = PhonePlace.room(number)).width(PosterWide), onClick)
    }
    KinoLook.BIG -> Picture(Modifier.size(BigWide, BigTall), onClick) {
        kinoStillArt(film.still() ?: film.poster, BigWide) {
            Words(film.name, posterLine(film.year.takeIf { it > 0 }, film.mark))
        }
    }
    KinoLook.WIDE -> WideCard(film, onClick = onClick)
    else -> PhonePoster(film, Modifier.width(PosterWide), onClick)
}

@Composable
internal fun WideCard(film: KinoItem, modifier: Modifier = Modifier.width(Wide), progress: Float? = null, onClick: () -> Unit) =
    Column(modifier.clip(Round).clickable(onClick = felt(action = onClick))) {
        Box(Modifier.fillMaxWidth().aspectRatio(Wide / WideTall)) {
            PosterArt(film.wide, Modifier.fillMaxSize())
            ClipTime(film, MobileType.Label, edge = 6.dp, inner = 5.dp, radius = 4.dp)
            progress?.let { MobileProgress(it, Modifier.align(Alignment.BottomCenter).padding(8.dp)) }
        }
        Text(
            film.name, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), style = MobileType.Line, color = StageColors.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // The line keeps its room when nothing is known: the cards of a row are all of one height.
        Quiet((if (film.isClip) clipDate(film) else posterLine(film.year.takeIf { it > 0 }, film.mark)).orEmpty(), Modifier.padding(2.dp))
    }

/** The way from a row of clips to all of them. */
@Composable
internal fun AllClips(tube: KinoTube, modifier: Modifier, onClick: () -> Unit) = Picture(modifier, onClick) {
    kinoClipsArt(tube, 24.dp, MobileType.Button, MobileType.Line)
}

/** How wide a tile is in a row. */
private val KinoLook.tileWide: Dp
    get() = when (this) {
        KinoLook.STUDIO -> StudioWide
        KinoLook.FAN -> FanWide
        else -> TileWide
    }

/** A tile [wide] across, of the same shape in a row and in the grid. */
@Composable
internal fun TileCard(tile: KinoTile, look: KinoLook, wide: Dp = look.tileWide, onClick: () -> Unit) = when (look) {
    KinoLook.STUDIO -> Box(Modifier.size(wide, wide * (StudioTall / StudioWide)).clickable(onClick = felt(action = onClick))) {
        kinoStudioArt(tile, wide, Corner) { Name(tile.name, Modifier.padding(horizontal = 8.dp)) }
    }
    // The front poster stands out over its card: nothing cuts it.
    KinoLook.FAN -> Column(Modifier.width(wide).clickable(onClick = felt(action = onClick)).padding(top = 8.dp)) {
        Box(Modifier.size(wide, wide * (FanTall / FanWide))) { kinoFanArt(tile.fan, wide, Corner) }
        Text(
            tile.name, Modifier.padding(top = 8.dp), style = MobileType.Line, color = StageColors.Text, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Quiet(tile.said(), Modifier.padding(top = 2.dp))
    }
    else -> Picture(Modifier.size(wide, wide * (TileTall / TileWide)), onClick) { kinoStillArt(tile.pic, wide) { Words(tile.name) } }
}

@Composable
private fun Picture(modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.clip(Round).clickable(onClick = felt(action = onClick)), content = content)

@Composable
private fun BoxScope.Words(name: String, line: String? = null) = Column(
    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(WordsGround)
        .padding(horizontal = 12.dp, vertical = 8.dp),
) {
    Name(name)
    if (line != null) Text(line, style = MobileType.Label, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Name(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MobileType.Button, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun Quiet(text: String, modifier: Modifier) =
    Text(text, modifier, style = MobileType.Label, color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** A plain strip under the words on a picture, with no fading. */
private val WordsGround = Color.Black.copy(alpha = 0.72f)
private val Corner = 4.dp
private val Round = RoundedCornerShape(Corner)
private val PosterWide = 110.dp
private val PhonePlace = PlaceLook(171.dp, 4.dp, 31.dp, 8.dp, rooms = listOf(48.dp, 68.dp, 124.dp))
private val BigWide = 320.dp
private val BigTall = 180.dp
private val Wide = 240.dp
private val WideTall = 135.dp
private val StudioWide = 136.dp
private val StudioTall = 76.dp
private val TileWide = 200.dp
private val TileTall = 113.dp
private val FanWide = 200.dp
private val FanTall = 134.dp
