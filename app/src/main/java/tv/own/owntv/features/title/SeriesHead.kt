@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.title

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.LocalInkFocus
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.mpx

/**
 * The top of a show's page, over its seasons: smaller than a film's, so that the first episodes are on the same screen.
 * In the light look the picture is a small one in the corner, and the poster before the words is left out.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.SeriesHead(ui: TitleUi, seasons: Int, screenW: Dp, onHeight: (Int) -> Unit, buttons: @Composable () -> Unit) {
    val edge = screenW * EDGE
    val poster = min(POSTER.mpx, screenW * POSTER_ACROSS)
    val small = if (DevicePerf.lite) SmallPicture(screenW) else null
    if (small != null) {
        TitlePicture(ui, series = true, small)
    } else {
        Box(Modifier.padding(start = edge, top = TOP.mpx)) { TitlePoster(ui.poster, series = true, poster) }
    }
    val start = if (small != null) edge else edge + poster + GAP.mpx
    Column(
        Modifier.padding(start = start, top = TOP.mpx).width(if (small != null) small.words - edge else screenW * WORDS_ACROSS)
            .onSizeChanged { onHeight(it.height) }.heightIn(min = poster * POSTER_TALL),
        // The buttons at the poster's foot, the words right over them: what TMDB adds grows upwards.
        verticalArrangement = Arrangement.Bottom,
    ) {
        Column {
            TitleOrigin(ui, Modifier.padding(bottom = 6.mpx), large = false)
            TitleName(ui.title, NAME)
            WaitBreath(ui.waits) {
                TitleLines(
                    ui, Modifier.padding(top = 12.mpx),
                    tagline = 1,
                    more = if (seasons > 0) pluralStringResource(R.plurals.home_trending_seasons, seasons, seasons) else null,
                )
            }
        }
        FlowRow(
            Modifier.padding(top = (BUTTONS_UNDER - 8).mpx).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(14.mpx), verticalArrangement = Arrangement.spacedBy(10.mpx),
        ) { CompositionLocalProvider(LocalInkFocus provides true) { buttons() } }
    }
}

/**
 * The picture behind it, ending over the seasons; it does not move, only the episodes do. The light look has none.
 * One even shade to its end: a clear place between the clock and the seasons was a bright spot on the page.
 */
@Composable
internal fun BoxScope.SeriesBackdrop(url: String?, screenW: Dp) {
    if (DevicePerf.lite) return
    val across = screenW * PICTURE_WIDTH
    TitleBackdrop(
        url, page = null, Shade.Wide, Modifier.align(Alignment.TopEnd).size(across, min(across / PICTURE_RATIO, SEASONS.mpx)),
    )
}

/** The buttons that come with TMDB, and so stand last: the ones before them keep their places. */
@Immutable
internal class LateButtons(
    val details: FocusRequester = FocusRequester(),
    val trailer: FocusRequester = FocusRequester(),
)

@Composable
internal fun SeriesLateButtons(at: LateButtons, onDetails: (() -> Unit)?, onTrailer: (() -> Unit)?) {
    if (onDetails != null) {
        StageButton(
            text = stringResource(R.string.title_details), onClick = onDetails, height = BUTTON.mpx, textSize = 20,
            modifier = Modifier.focusRequester(at.details),
        )
    }
    if (onTrailer != null) {
        StageButton(
            text = null, onClick = onTrailer, icon = OwnTVIcon.PLAY_CIRCLE, round = true, height = BUTTON.mpx, textSize = 20,
            modifier = Modifier.named(stringResource(R.string.content_play_trailer)).focusRequester(at.trailer),
        )
    }
}

private const val EDGE = 84f / 1920
private const val WORDS_ACROSS = 1080f / 1920
private const val POSTER = 253
private const val POSTER_ACROSS = 253f / 1920
private const val TOP = 104

/** No season stands higher. */
private const val SEASONS = 496
private const val GAP = 40
private const val NAME = 56
private const val BUTTON = 60
