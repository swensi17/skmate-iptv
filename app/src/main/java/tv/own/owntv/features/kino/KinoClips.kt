@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.kino

import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoTube
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** The card after a row of a channel or a category: all that is in it. */
internal const val ALL_CLIPS = "all"

/** While a channel is on screen its next page is read before the viewer comes to the end; a search goes through all. */
@Composable
internal fun ClipsAhead(vm: KinoViewModel, view: KinoView, grid: LazyGridState) {
    val query by vm.query.collectAsStateWithLifecycle()
    val clips = view.clips ?: return
    val isSearching = query.isNotBlank()
    LaunchedEffect(clips.tube.id, clips.tube.count, clips.pages, clips.isWaiting, isSearching, grid) {
        if (!clips.isWaiting) return@LaunchedEffect
        if (isSearching) {
            vm.allClips(clips.tube)
            return@LaunchedEffect
        }
        // The clips that come with the catalogue are only its beginning.
        if (clips.pages > 0) snapshotFlow { grid.isNearEnd() }.first { it }
        vm.moreClips(clips.tube)
    }
}

private fun LazyGridState.isNearEnd(): Boolean = layoutInfo.let { info ->
    val seen = info.visibleItemsInfo
    seen.isNotEmpty() && isNearEnd(seen.last().index, seen.size, info.totalItemsCount)
}

/** Two screens or less are left under the [last] card in sight. */
internal fun isNearEnd(last: Int, inSight: Int, all: Int): Boolean = last + inSight * SCREENS_AHEAD >= all - 1

/** Opens the channel whole; as large as the pictures of the clips beside it. */
@Composable
internal fun AllCard(tube: KinoTube, modifier: Modifier, onClick: () -> Unit) = StageSurface(
    onClick, StageRadii.Poster, modifier.size(WIDE.mpx, WIDE_TALL.mpx), StageFocus.POSTER,
) {
    Box(Modifier.matchParentSize().clip(RoundedCornerShape(StageRadii.Poster))) {
        kinoClipsArt(tube, BLUR.mpx, stageText(ALL, BOLD), stageText(ALL_NUMBER, 500))
    }
}

/** The newest clip or the first film of [tube] large and out of focus, and over it how many there are. */
@Composable
internal fun BoxScope.kinoClipsArt(tube: KinoTube, blur: Dp, name: TextStyle, number: TextStyle) {
    val url = (tube.clips.firstOrNull() ?: tube.films.firstOrNull())?.wide
    val isBlurred = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !DevicePerf.lite
    val context = LocalContext.current
    // Where nothing can be blurred a picture of a few dots, stretched, looks the same.
    val picture = remember(url, isBlurred, context) {
        ImageRequest.Builder(context).data(url).scale(Scale.FILL).precision(Precision.EXACT)
            .size(if (isBlurred) SOFT_WIDE else DOTS_WIDE, if (isBlurred) SOFT_TALL else DOTS_TALL).build()
    }
    Box(Modifier.matchParentSize().background(Color(0xFF30363B))) {
        AsyncImage(
            picture, contentDescription = null,
            Modifier.fillMaxSize().graphicsLayer { scaleX = LARGER; scaleY = LARGER }.then(if (isBlurred) Modifier.blur(blur / LARGER) else Modifier),
            contentScale = ContentScale.Crop, colorFilter = Lively,
        )
        Column(
            Modifier.fillMaxSize().background(Veil).padding(blur / 2),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ArtLine(stringResource(if (tube.count > 0) R.string.kino_clips else R.string.kino_all), name, Color.White)
            if (tube.isCounted) ArtLine(tube.size.toString(), number, Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun ArtLine(text: String, style: TextStyle, color: Color) =
    Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** How long a clip is, in the corner of its card. */
@Composable
internal fun BoxScope.ClipTime(film: KinoItem, style: TextStyle, edge: Dp, inner: Dp, radius: Dp) {
    if (film.seconds <= 0) return
    Text(
        formatTimestamp(film.seconds * 1000L),
        Modifier.align(Alignment.BottomEnd).padding(edge).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(radius))
            .padding(horizontal = inner, vertical = inner * 0.6f),
        style = style, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** When a clip came out, under its name. */
@Composable
internal fun clipDate(film: KinoItem): String? {
    val locale = LocalConfiguration.current.locales[0]
    return remember(film.cameOut, locale) { clipDate(film.cameOut, DateFormat.getBestDateTimePattern(locale, "yLLLL"), locale) }
}

/** "2026-12" by [pattern], without the Russian word for a year at its end; an old clip has the year alone. */
internal fun clipDate(cameOut: String, pattern: String, locale: Locale): String? {
    val month = try {
        SimpleDateFormat("yyyy-MM", Locale.ROOT).parse(cameOut)
    } catch (_: ParseException) {
        null
    }
    return if (month == null) cameOut.ifEmpty { null } else SimpleDateFormat(pattern.withoutYearWord(), locale).format(month)
}

internal fun String.withoutYearWord(): String = replace(YearWord, "")

private val YearWord = Regex("""\s*'?г'?\.?'?$""")
private val Veil = Color(12, 14, 16).copy(alpha = 0.3f)
private val Lively = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.35f) })
private const val LARGER = 1.6f
private const val SOFT_WIDE = 160
private const val SOFT_TALL = 90
private const val DOTS_WIDE = 16
private const val DOTS_TALL = 9
private const val SCREENS_AHEAD = 2
private const val ALL = 28
private const val ALL_NUMBER = 22
private const val BOLD = 700

/** As soft as the web app's blur of 26 px: a radius here is about half as strong. */
private const val BLUR = 45
