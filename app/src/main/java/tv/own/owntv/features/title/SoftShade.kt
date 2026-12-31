@file:Suppress("MagicNumber")

package tv.own.owntv.features.title

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.pictureVeil

/** How a picture goes into the page, and where it is clear. */
internal enum class Shade {
    /** Words may lie anywhere on it: the start and the foot go into the page, the rest is as dense as they need. */
    Wide,

    /** The page of a film: the words end at [WORDS_END], and the end of the picture is clear. */
    Film,

    /** The page of a show: the same, but for the corner under the clock. */
    Show,

    /** The page of a phone upright: the foot alone goes into the page. */
    Tall,

    /** The picture has a place of its own: its side to the words goes into the page. */
    Side,
}

/** The [page] colour over a picture, as dense as words ask for ([dense]) where they lie, see [Shade]. */
internal data class SoftShade(val shade: Shade, val page: Color, val dense: Float, val isRtl: Boolean) {
    private val start: FloatArray = when (shade) {
        Shade.Wide -> floatArrayOf(0f, 1f, 0.16f, max(dense, NEAR_START), 0.36f, dense)
        Shade.Film, Shade.Show ->
            floatArrayOf(0f, 1f, 0.16f, max(dense, NEAR_START), 0.36f, dense, WORDS_END, dense, 0.94f, CLEAR)
        Shade.Tall -> floatArrayOf(0f, dense)
        Shade.Side -> floatArrayOf(0f, 1f, 0.34f, 0f)
    }

    /** How dense it is at [x] from the reading start and [y] from the top, both 0..1. */
    fun at(x: Float, y: Float): Float {
        val across = along(start, x)
        val sides = if (shade == Shade.Show) max(across, dense * along(ClockX, x) * along(ClockY, y)) else across
        val foot = if (shade == Shade.Side) 0f else along(Foot, y)
        return 1f - (1f - sides) * (1f - foot)
    }

    /** One small picture, stretched over the large one. */
    fun paint(): Bitmap {
        val rgb = page.toArgb() and RGB
        val pixels = IntArray(ACROSS * DOWN) { i ->
            val x = (i % ACROSS) / (ACROSS - 1f)
            val alpha = at(if (isRtl) 1f - x else x, (i / ACROSS) / (DOWN - 1f))
            ((alpha * OPAQUE).roundToInt() shl ALPHA_SHIFT) or rgb
        }
        return Bitmap.createBitmap(pixels, ACROSS, DOWN, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        val Foot = floatArrayOf(0.55f, 0f, 0.82f, 0.6f, 1f, 1f)

        /** The clock of the shell: full where it stands, gone a good way before. */
        val ClockX = floatArrayOf(0.5f, 0f, 0.68f, 1f)
        val ClockY = floatArrayOf(0.24f, 1f, 0.48f, 0f)
        const val NEAR_START = 0.92f
        const val CLEAR = 0.1f
        const val ACROSS = 128
        const val DOWN = 72
        const val RGB = 0xFFFFFF
        const val OPAQUE = 255
        const val ALPHA_SHIFT = 24

        /** [stops]: a place and how dense it is there, one after another. */
        fun along(stops: FloatArray, place: Float): Float {
            if (place <= stops[0]) return stops[1]
            for (i in 2 until stops.size step 2) {
                if (place > stops[i]) continue
                val part = (place - stops[i - 2]) / (stops[i] - stops[i - 2])
                return stops[i - 1] + (stops[i + 1] - stops[i - 1]) * part
            }
            return stops.last()
        }
    }
}

/** Each is painted once while the app runs, and never on the main thread: see [rememberSoftShade] and [Melt]. */
internal class SoftShades(private val paint: (SoftShade) -> Bitmap = SoftShade::paint) {
    private val done = ConcurrentHashMap<SoftShade, ImageBitmap>()

    fun ready(shade: SoftShade): ImageBitmap? = done[shade]

    @Synchronized
    fun of(shade: SoftShade): ImageBitmap = done[shade] ?: run {
        // A theme has a few; the bound is for a colour somebody may set in motion.
        if (done.size >= MANY) done.clear()
        paint(shade).asImageBitmap().also { done[shade] = it }
    }

    private companion object {
        const val MANY = 16
    }
}

internal val softShades = SoftShades()
internal val LocalSoftShades = staticCompositionLocalOf { softShades }

/** Null until it is painted, which takes a few frames once in a theme: the picture itself is still on its way then. */
@Composable
internal fun rememberSoftShade(shade: Shade, page: Color): State<ImageBitmap?> {
    val shades = LocalSoftShades.current
    val dense = pictureVeil(page, StageColors.Body, LEAST_DENSE).alpha
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val asked = remember(shade, page, dense, isRtl) { SoftShade(shade, page, dense, isRtl) }
    val painted = remember(shades, asked) { mutableStateOf(shades.ready(asked)) }
    LaunchedEffect(shades, asked) {
        if (painted.value == null) painted.value = withContext(Dispatchers.Default) { shades.of(asked) }
    }
    return painted
}

/** Where the words of a page end, from the start of the page and from the start of the picture behind them. */
internal const val PAGE_WORDS_END = 0.78f
internal const val WORDS_END = (PAGE_WORDS_END - (1f - PICTURE_WIDTH)) / PICTURE_WIDTH

/** Under words it is no thinner than this, whatever the colours of the theme. */
internal const val LEAST_DENSE = 0.72f
