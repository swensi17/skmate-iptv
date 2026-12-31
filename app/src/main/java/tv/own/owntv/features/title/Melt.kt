package tv.own.owntv.features.title

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A picture made thin as it is loaded, off the main thread, where [shade] is dense: whatever lies under it shows
 * through. For the ground of the shell, which is no plain colour: a veil of one ended on it with a line. On screen it
 * is a picture like any other. It is cut to [ratio] by [across] and [down] (-1..1), so that its edges are the edges
 * that go thin.
 */
internal class Melt(
    private val shade: SoftShade,
    private val ratio: Float,
    private val across: Float,
    private val down: Float,
    private val shades: SoftShades = softShades,
) : Transformation() {
    override val cacheKey = "melt-${shade.shade}-${shade.dense}-${shade.isRtl}-$ratio-$across-$down"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val wide = min(input.width, (input.height * ratio).roundToInt()).coerceAtLeast(1)
        val tall = min(input.height, (wide / ratio).roundToInt()).coerceAtLeast(1)
        val left = ((input.width - wide) * (1f + across) / 2f).roundToInt()
        val top = ((input.height - tall) * (1f + down) / 2f).roundToInt()
        val whole = Rect(0, 0, wide, tall)
        val made = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
        Canvas(made).run {
            drawBitmap(input, Rect(left, top, left + wide, top + tall), whole, null)
            val out = Paint(Paint.FILTER_BITMAP_FLAG)
            out.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            drawBitmap(shades.of(shade).asAndroidBitmap(), null, whole, out)
        }
        return made
    }
}

/** A picture [ratio] wide that goes into whatever is under it, see [Melt]; [dense] where words lie on it. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun MeltedPicture(
    url: String,
    shade: Shade,
    dense: Float,
    ratio: Float,
    modifier: Modifier = Modifier,
    focus: BiasAlignment = FaceHigh,
) {
    val context = LocalContext.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The same picture cut or thinned anew stands as it was until it is made.
    var shown by remember(url) { mutableStateOf<MemoryCache.Key?>(null) }
    val request = remember(url, shade, dense, ratio, focus, isRtl) {
        val across = if (isRtl) -focus.horizontalBias else focus.horizontalBias
        val melt = Melt(SoftShade(shade, Color.Black, dense, isRtl), ratio, across, focus.verticalBias)
        ImageRequest.Builder(context).data(url).transformations(melt)
            .placeholderMemoryCacheKey(shown).build()
    }
    AsyncImage(
        request, contentDescription = null, modifier.fillMaxSize(),
        onSuccess = { shown = it.result.memoryCacheKey }, contentScale = ContentScale.Crop,
    )
}

internal val FaceHigh = BiasAlignment(0f, -0.4f)
