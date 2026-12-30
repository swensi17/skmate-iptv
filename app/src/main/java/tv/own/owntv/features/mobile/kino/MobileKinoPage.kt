@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kino

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.isSeen
import tv.own.owntv.core.kino.playId
import tv.own.owntv.core.kino.share
import tv.own.owntv.features.kino.KinoSaid
import tv.own.owntv.features.kino.KinoViewModel
import tv.own.owntv.features.kino.placeIn
import tv.own.owntv.features.kino.rememberKinoActions
import tv.own.owntv.features.kino.rememberKinoMeta
import tv.own.owntv.features.kino.rememberKinoSaid
import tv.own.owntv.features.kino.rememberKinoUi
import tv.own.owntv.features.kino.rememberPageOf
import tv.own.owntv.features.kino.rememberPlaceOnly
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.live.MobileProgress
import tv.own.owntv.features.mobile.vod.BACKDROP
import tv.own.owntv.features.mobile.vod.PosterArt
import tv.own.owntv.features.mobile.vod.VodPage
import tv.own.owntv.features.mobile.vod.phoneMore
import tv.own.owntv.features.mobile.vod.phoneTrailer
import tv.own.owntv.features.mobile.vod.trailerToWatch
import tv.own.owntv.features.title.FilmTrailer
import tv.own.owntv.features.title.MorePlace
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** A film of the hall on the page every film has. */
@Composable
internal fun MobileKinoPage(film: KinoItem, playback: MobilePlayback, onBack: () -> Unit, place: MorePlace, onOpen: (KinoItem) -> Unit) {
    val vm: KinoViewModel = koinViewModel()
    val mode by playback.models.movies.metadataMode.collectAsStateWithLifecycle()
    val told = rememberKinoMeta(film, vm)
    val meta = told.meta
    val said = rememberKinoSaid(film, vm)
    val ui = rememberKinoUi(film, told, said, BACKDROP)
    val clip = phoneTrailer(ui.takeIf { mode.enrich }, meta, watching = vm.reel != null)
    VodPage(
        ui, picture = ui.backdrop != null, actions = rememberKinoActions(film, vm, playback::movie),
        favourite = false, onFavourite = null, onBack = onBack,
        clip = clip, clipKey = meta.trailerToWatch(mode.enrich),
        more = if (film.isClip) rememberPlaceOnly(place) else phoneMore(rememberPageOf(film), mode.enrich, place),
        rows = {
            if (film.isParted) item(key = "parts") { Parts(film, vm, playback, clip) }
            if (said.near.isNotEmpty()) item(key = "near") { Near(said, place, onOpen) }
        },
    )
}

/** The other clips of the channel. */
@Composable
private fun Near(said: KinoSaid, place: MorePlace, onOpen: (KinoItem) -> Unit) = Column(Modifier.padding(top = 24.dp)) {
    Text(
        stringResource(R.string.kino_more_from, said.tube), Modifier.padding(horizontal = Edge), style = MobileType.Heading,
        color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    MobileStrip(
        state = place.strip("near"), contentPadding = PaddingValues(start = Edge, end = Edge, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(Gap),
    ) {
        items(said.near, key = { it.key }) { WideCard(it, Modifier.width(NearWide)) { onOpen(it) } }
    }
}

@Composable
private fun Parts(film: KinoItem, vm: KinoViewModel, playback: MobilePlayback, clip: FilmTrailer?) {
    val places by vm.places.collectAsStateWithLifecycle()
    Column(Modifier.padding(top = 24.dp)) {
        Text(
            stringResource(R.string.kino_parts), Modifier.padding(horizontal = Edge), style = MobileType.Heading,
            color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        MobileStrip(
            contentPadding = PaddingValues(start = Edge, end = Edge, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(Gap),
        ) {
            items(film.links.size) { part ->
                val at = places[film.playId(part)]
                val play = {
                    clip?.stop()
                    vm.start(film, part, places.placeIn(film, part), playback::movie)
                }
                Column(Modifier.width(PartWide).clip(RoundedCornerShape(12.dp)).clickable(onClick = felt(action = play))) {
                    Box(Modifier.size(PartWide, PartTall)) {
                        PosterArt(film.still() ?: film.poster, Modifier.fillMaxSize())
                        if (at?.isSeen == true) {
                            OwnTVIcon(OwnTVIcon.CHECK, StageColors.Text, Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp))
                        } else if (at != null) {
                            MobileProgress(at.share, Modifier.align(Alignment.BottomCenter).padding(8.dp))
                        }
                    }
                    Text(
                        stringResource(R.string.kino_part, part + 1), Modifier.padding(top = 6.dp, start = 2.dp),
                        style = MobileType.Line, color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private val NearWide = 208.dp
private val PartWide = 200.dp
private val PartTall = 113.dp
