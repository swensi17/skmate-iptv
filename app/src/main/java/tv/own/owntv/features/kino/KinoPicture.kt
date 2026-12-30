@file:Suppress("MagicNumber")

package tv.own.owntv.features.kino

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

/** The widths TMDB and SkMate's server keep of every picture. */
private val Widths = listOf(185, 342, 500, 780, 1280)
private val Sized = Regex("""^(https://image\.tmdb\.org/t/p/)w(\d+)(/[^/]+)$""")

/** The same picture no larger than a card [wide] points across needs, and never larger than it was. */
internal fun pictureFor(url: String, wide: Int): String = Sized.replace(url) { found ->
    val (before, own, file) = found.destructured
    Widths.firstOrNull { it >= wide && it < own.toInt() }?.let { "${before}w$it$file" } ?: found.value
}

/**
 * A picture of the hall for a card [width] across. A weak TV keeps it in the size it is drawn in, three times smaller
 * in the memory, and shows it at once.
 */
@Composable
internal fun kinoPicture(url: String?, width: Dp): ImageRequest? {
    if (url.isNullOrBlank()) return null
    val context = LocalContext.current
    val wide = with(LocalDensity.current) { width.roundToPx() }
    return remember(url, wide, context) {
        ImageRequest.Builder(context).data(pictureFor(url, wide)).apply {
            if (DevicePerf.weak) precision(Precision.EXACT).crossfade(false)
        }.build()
    }
}

/** The art of a card, or an icon in its place. */
@Composable
internal fun kinoPosterArt(url: String?, width: Dp) =
    Box(Modifier.fillMaxSize().background(StageColors.Ink.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        val picture = kinoPicture(url, width)
        if (picture != null) {
            AsyncImage(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            OwnTVIcon(OwnTVIcon.MOVIES, StageColors.Dim, Modifier.size(48.mpx))
        }
    }
