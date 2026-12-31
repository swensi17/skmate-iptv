@file:Suppress("FunctionNaming", "LongParameterList", "MagicNumber")

package tv.own.owntv.features.title

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.min
import coil3.compose.AsyncImage
import kotlin.math.ceil
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.pictureVeil

/**
 * The picture of a title going into the [page], see [Shade], or into whatever is under it without one. The page over it
 * is one small picture that is ready when the theme has been seen once: no layer and nothing worked out in a frame.
 * While [clip] runs the picture gives way to it, under the same shade.
 */
@Composable
internal fun TitleBackdrop(
    url: String?,
    page: Color?,
    shade: Shade,
    modifier: Modifier = Modifier,
    clip: FilmTrailer? = null,
) {
    if (url.isNullOrBlank()) return
    if (page == null) {
        val dense = pictureVeil(titlePageColor, StageColors.Body, LEAST_DENSE).alpha
        BoxWithConstraints(modifier) { MeltedPicture(url, shade, dense, maxWidth / maxHeight, Modifier.fillMaxSize()) }
        return
    }
    val over by rememberSoftShade(shade, page)
    Box(
        // A clip grown past its black bands stays within the picture.
        modifier.then(if (clip != null) Modifier.clipToBounds() else Modifier).drawWithContent {
            val soft = over
            if (soft == null) {
                drawRect(page)
            } else {
                drawContent()
                drawImage(soft, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()))
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        var still: Modifier = Modifier.fillMaxSize()
        if (clip != null) {
            trailerPicture(clip)
            val left = stillOver(clip)
            still = still.graphicsLayer { alpha = left() }
        }
        AsyncImage(url, contentDescription = null, still, contentScale = ContentScale.Crop, alignment = FaceHigh)
    }
}

/** At the top end of the page, [across] wide, and up with it as it scrolls. */
@Composable
internal fun BoxScope.BackdropBehind(
    url: String?,
    page: Color,
    list: LazyListState,
    across: Dp,
    shade: Shade = Shade.Wide,
    clip: FilmTrailer? = null,
) = TitleBackdrop(
    url, page, shade,
    Modifier.align(Alignment.TopEnd).width(across).aspectRatio(PICTURE_RATIO).goesWith(list),
    clip,
)

/** What a film's page has behind it or, in the light look, in its corner. */
@Composable
internal fun BoxScope.PageBehind(
    ui: TitleUi,
    page: Color,
    list: LazyListState,
    across: Dp,
    small: SmallPicture?,
    clip: FilmTrailer?,
) = if (small != null) {
    TitlePicture(ui, series = false, small, Modifier.goesWith(list), clip)
} else {
    BackdropBehind(ui.backdrop, page, list, across * PICTURE_WIDTH, Shade.Film, clip)
}

/** Up with the head of the page as it scrolls, and not drawn at all once the head is gone. */
private fun Modifier.goesWith(list: LazyListState) = graphicsLayer {
    val isNear = list.firstVisibleItemIndex == 0
    alpha = if (isNear) 1f else 0f
    translationY = if (isNear) -list.firstVisibleItemScrollOffset.toFloat() else 0f
}

/**
 * The light look's picture: a small one in the top end corner with no words on it, its side to them going into the
 * page. A title without a picture has its poster there, once it is known that no picture comes; one without a poster
 * has nothing.
 */
@Composable
internal fun BoxScope.TitlePicture(
    ui: TitleUi,
    series: Boolean,
    place: SmallPicture,
    modifier: Modifier = Modifier,
    clip: FilmTrailer? = null,
) {
    val at = Modifier.align(Alignment.TopEnd).padding(top = place.edge, end = place.edge).then(modifier)
    val round = RoundedCornerShape(StageRadii.Poster)
    if (!ui.backdrop.isNullOrBlank()) {
        TitleBackdrop(
            ui.backdrop, titlePageColor, Shade.Side, at.size(place.wide, place.wide / PICTURE_RATIO).clip(round), clip,
        )
    } else if (!ui.waits && !ui.poster.isNullOrBlank()) {
        Box(at.size(place.poster, place.poster * POSTER_TALL).clip(round)) {
            VodPosterArt(ui.poster, if (series) OwnTVIcon.SERIES else OwnTVIcon.MOVIES)
        }
    }
}

/** Where the small picture stands on a page [across] wide: as drawn, and less when the interface is enlarged. */
internal class SmallPicture(across: Dp) {
    val edge: Dp = min(EDGE.mpx, across * (EDGE / DESIGN))
    val wide: Dp = min(WIDE.mpx, across * (WIDE / DESIGN))
    val poster: Dp = wide * (POSTER / WIDE)

    /** Where the words beside it end, from the start of the page. */
    val words: Dp = across - edge - wide - min(GAP.mpx, across * (GAP / DESIGN))

    private companion object {
        /** The page as wide as it is at the usual size of the interface. */
        const val DESIGN = 1728f
        const val EDGE = 96f
        const val WIDE = 640f
        const val POSTER = 240f
        const val GAP = 48f
    }
}
