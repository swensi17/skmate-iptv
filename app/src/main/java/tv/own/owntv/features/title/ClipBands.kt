package tv.own.owntv.features.title

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The share of a clip's 16:9 picture that is black on each side: [x] left and right, [y] above and below. */
internal data class Bands(val x: Float, val y: Float)

/** The black bands of a clip, read from the 480 by 360 frames YouTube cut out of it, the 16:9 picture in the middle. */
internal object ClipBands {
    private val FRAMES = listOf("hq1", "hq2", "hq3")
    const val WIDTH = 480
    const val HEIGHT = 360

    /** YouTube's own bars above and below the 16:9 picture in a 4:3 frame. */
    const val TOP = 45

    /** Darker than this over the whole line is a band, not a picture. */
    private const val DARK = 34
    private const val STEP = 4
    private const val LEAST_LIT = 3

    /** The widest film there is (2.76:1) in a 16:9 clip. */
    private const val MOST = 1.56f
    private const val WIDEST_BAND = 0.4f
    private const val NOTHING = 1.01f

    /** A pixel or two more: the edge of a band is soft. */
    private const val SOFT_EDGE = 1.015f
    private const val WAIT_MS = 4_000L
    private const val BYTE = 0xFF
    private const val RED = 16
    private const val GREEN = 8

    private val known = ConcurrentHashMap<String, Float>()

    /** Null: the frame is black all over and says nothing. */
    fun of(px: IntArray): Bands? {
        val tall = HEIGHT - 2 * TOP
        val row = { y: Int -> (0 until WIDTH step STEP).count { lit(px[(TOP + y) * WIDTH + it]) } > LEAST_LIT }
        val col = { x: Int -> (TOP until HEIGHT - TOP step STEP).count { lit(px[it * WIDTH + x]) } > LEAST_LIT }
        val top = (0 until tall).firstOrNull(row) ?: return null
        val bottom = (0 until tall).first { row(tall - 1 - it) }
        val left = (0 until WIDTH).firstOrNull(col) ?: 0
        val right = (0 until WIDTH).firstOrNull { col(WIDTH - 1 - it) } ?: 0
        return Bands(minOf(left, right) / WIDTH.toFloat(), minOf(top, bottom) / tall.toFloat())
    }

    /** How much a clip grows to hide its bands: the brightest frame decides, a dark scene is no band. */
    fun growOf(bands: List<Bands?>): Float {
        val seen = bands.filterNotNull()
        if (seen.isEmpty()) return 1f
        val widest = maxOf(share(seen.minOf { it.x }), share(seen.minOf { it.y }))
        return if (widest < NOTHING) 1f else minOf(MOST, widest * SOFT_EDGE)
    }

    private fun share(band: Float) = 1f / (1f - 2f * minOf(band, WIDEST_BAND))

    private fun lit(argb: Int) = maxOf(argb shr RED and BYTE, argb shr GREEN and BYTE, argb and BYTE) > DARK

    /** How much the clip [key] is to grow; 1 when it has no bands, or its frames did not come. */
    suspend fun grow(context: Context, key: String): Float {
        known[key]?.let { return it }
        val bands = coroutineScope { FRAMES.map { async { frame(context, key, it) } }.awaitAll() }
        val grow = growOf(bands)
        if (bands.any { it != null }) known[key] = grow
        return grow
    }

    private suspend fun frame(context: Context, key: String, name: String): Bands? = withContext(Dispatchers.Default) {
        val address = "https://i.ytimg.com/vi/$key/$name.jpg"
        val request = ImageRequest.Builder(context).data(address).allowHardware(false).build()
        val image = withTimeoutOrNull(WAIT_MS) { SingletonImageLoader.get(context).execute(request).image }
        val bitmap = image?.toBitmap()?.takeIf { it.width == WIDTH && it.height == HEIGHT } ?: return@withContext null
        val px = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(px, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        of(px)
    }
}
