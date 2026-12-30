@file:Suppress("MagicNumber", "MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.title

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlin.math.ceil
import kotlin.math.roundToInt
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs

/** How dense the page colour lies over a picture: [across] from the reading start to the end, [down] from top to bottom. */
internal class Shade(val across: List<Pair<Float, Float>>, val down: List<Pair<Float, Float>>, private val corner: Float = 0f) {
    /** At [x] and [y] of the picture, both 0..1: the two veils one over the other, and the one under the clock. */
    fun at(x: Float, y: Float): Float = 1f - (1f - along(across, x)) * (1f - along(down, y)) * (1f - corner * along(ClockX, x) * along(ClockY, y))

    private fun along(stops: List<Pair<Float, Float>>, place: Float): Float {
        val after = stops.indexOfFirst { it.first >= place }
        if (after <= 0) return if (after == 0) stops.first().second else stops.last().second
        val (from, a) = stops[after - 1]
        val (to, b) = stops[after]
        return a + (b - a) * ((place - from) / (to - from))
    }

    companion object {
        /** The words lie over the start of the picture; its foot goes into the page. */
        val Wide = Shade(
            across = listOf(0f to 1f, 0.2f to 0.86f, 0.5f to 0.64f, 0.75f to 0.3f, 1f to 0.1f),
            down = listOf(0f to 0f, 0.5f to 0.05f, 0.8f to 0.6f, 1f to 1f),
        )

        /** The same under the shell's clock in the light theme: its dark digits were lost on a dark picture. */
        val WideLight = Shade(Wide.across, Wide.down, corner = 0.85f)

        /** Nothing but the foot of it is under words. */
        val Tall = Shade(across = listOf(0f to 0f, 1f to 0f), down = listOf(0f to 0.1f, 0.45f to 0.1f, 1f to 1f))

        /** Where the clock stands: full from here, gone a good way before. */
        private val ClockX = listOf(0f to 0f, 0.4f to 0f, 0.5f to 0.15f, 0.64f to 0.85f, 0.74f to 1f, 1f to 1f)
        private val ClockY = listOf(0f to 1f, 0.14f to 1f, 0.22f to 0.85f, 0.34f to 0.15f, 0.44f to 0f, 1f to 0f)
    }
}

/**
 * The picture behind a title, going into the [page] at its edges. The veil is one small image made once and stretched:
 * no layer of its own, no blur, one quad a frame. The picture comes in once, and at once on a weak device.
 * Without a [page] the picture itself goes thin there: the shell's light ground is no plain colour, and a plain veil
 * ended on it with a line. That takes a layer, drawn once for a picture that stands still. While [clip] runs the
 * picture gives way to it, under the same veil.
 */
@Suppress("FunctionNaming")
@Composable
internal fun TitleBackdrop(
    url: String?,
    page: Color?,
    shade: Shade,
    modifier: Modifier = Modifier,
    clip: FilmTrailer? = null,
) {
    if (url.isNullOrBlank()) return
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val veil = remember(page, shade, rtl) { veil(page ?: Color.Black, shade, rtl) }
    val context = LocalContext.current
    val request = remember(url) {
        val fade = if (DevicePerf.lite || !MotionPrefs.active) 0 else FADE_MS
        ImageRequest.Builder(context).data(url).crossfade(fade).build()
    }
    Box(
        // A clip grown past its black bands stays within the picture.
        modifier.then(if (clip != null) Modifier.clipToBounds() else Modifier).then(if (page == null) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier).drawWithContent {
            drawContent()
            val whole = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
            drawImage(veil, dstSize = whole, blendMode = if (page == null) BlendMode.DstOut else BlendMode.SrcOver)
        },
        contentAlignment = Alignment.Center,
    ) {
        var still: Modifier = Modifier.fillMaxSize()
        if (clip != null) {
            trailerPicture(clip)
            val left = stillOver(clip)
            still = still.graphicsLayer { alpha = left() }
        }
        AsyncImage(request, contentDescription = null, still, contentScale = ContentScale.Crop, alignment = FaceHigh)
    }
}

private fun veil(page: Color, shade: Shade, rtl: Boolean): ImageBitmap {
    val rgb = page.toArgb() and RGB
    val pixels = IntArray(VEIL_W * VEIL_H) { i ->
        val x = (i % VEIL_W) / (VEIL_W - 1f)
        val alpha = shade.at(if (rtl) 1f - x else x, (i / VEIL_W) / (VEIL_H - 1f))
        ((alpha * OPAQUE).roundToInt() shl ALPHA_SHIFT) or rgb
    }
    return Bitmap.createBitmap(pixels, VEIL_W, VEIL_H, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private val FaceHigh = BiasAlignment(0f, -0.4f)
private const val FADE_MS = 200
private const val VEIL_W = 128
private const val VEIL_H = 72
private const val RGB = 0xFFFFFF
private const val OPAQUE = 255
private const val ALPHA_SHIFT = 24
