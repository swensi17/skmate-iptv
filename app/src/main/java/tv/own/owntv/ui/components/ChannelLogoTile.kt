package tv.own.owntv.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.BitmapImage
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.ui.theme.mpx

/** Set where logos lie on the picture or on black whatever the theme: a white one needs no plate there. */
private val LocalLogoOnPicture = staticCompositionLocalOf { false }

@Composable
internal fun logoSurfaceLuminance(): Float =
    if (LocalLogoOnPicture.current) 0f else tv.own.owntv.ui.theme.StageColors.GlassOff.luminance()

/** [ChannelLogoTile] over the picture or on black. */
@Composable
fun pictureLogoTile(logoUrl: String?, modifier: Modifier = Modifier, fallback: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLogoOnPicture provides true) {
        ChannelLogoTile(logoUrl = logoUrl, modifier = modifier, fill = Color.Transparent, fallback = fallback)
    }
}

/**
 * A channel logo on its tile.
 *
 * Provider logos are overwhelmingly transparent PNGs, so a tile with a solid fill shows that fill
 * through the artwork as a black square around it. The fill is therefore drawn only when there is no
 * logo to show — while [fallback] is on screen, or after the image fails to load.
 *
 * Transparency alone is not enough, though: most logos are drawn for a light background, so a
 * dark-ink one (A&E, ABC) then disappears into the dark UI. Each logo's own ink is measured once and
 * the few that would be unreadable get a plate behind them, in the opposite luminance to the surface
 * they sit on. The artwork itself is never recoloured, and the tile never changes size, so a plate
 * appearing cannot shift the layout around it.
 */
@Composable
fun ChannelLogoTile(
    logoUrl: String?,
    modifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier.fillMaxSize(),
    fill: Color = tv.own.owntv.ui.theme.StageColors.Ink.copy(alpha = 0.04f),
    contentScale: ContentScale = ContentScale.Fit,
    fallback: @Composable () -> Unit,
) {
    // Keyed on the URL so a recycled row re-evaluates rather than inheriting the previous channel's outcome.
    // Two states: a logo that has come changes nothing in the tile where no placeholder waits for it, and made
    // of one with the failure it built every tile of a list a second time.
    var hasFailed by remember(logoUrl) { mutableStateOf(false) }
    var hasCome by remember(logoUrl) { mutableStateOf(false) }
    var ink by remember(logoUrl) { mutableStateOf(logoUrl?.let(logoInk::get) ?: LOGO_INK_NONE) }
    var pending by remember(logoUrl) { mutableStateOf<Bitmap?>(null) }
    val crop = remember(logoUrl) { mutableStateOf(logoUrl?.let(logoCrops::get)) }
    val showLogo = !logoUrl.isNullOrBlank() && !hasFailed

    // Measuring means reading every sampled pixel, so it happens off the main thread, once per logo
    // per run — the cache is consulted above before a row ever asks for it again.
    if (pending != null) LaunchedEffect(logoUrl, pending) {
        val bitmap = pending ?: return@LaunchedEffect
        val url = logoUrl ?: return@LaunchedEffect
        ink = measureLogo(url, bitmap)
        crop.value = logoCrops[url]
        pending = null
    }

    val surfaceLuminance = logoSurfaceLuminance()
    val background = if (showLogo) logoPlate(ink, surfaceLuminance) ?: Color.Transparent else fill

    // Hardware bitmaps cannot be read back pixel by pixel. Logo tiles are tiny, so giving up the
    // hardware config costs nothing and is what makes the ink measurement possible at all.
    val platformContext = LocalPlatformContext.current
    val request = remember(logoUrl, platformContext) { logoRequest(platformContext, logoUrl) }

    Box(modifier.background(background), contentAlignment = Alignment.Center) {
        // While the logo is on its way: a soft grey placeholder, so the row never pops from empty to full.
        if (showLogo && tv.own.owntv.features.shell.TvBoxNav && !hasCome) {
            Box(Modifier.matchParentSize().background(tv.own.owntv.ui.theme.StageColors.Text.copy(alpha = 0.06f), androidx.compose.foundation.shape.RoundedCornerShape(4.mpx)))
        }
        if (showLogo) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = contentScale,
                modifier = imageModifier,
                // The white frame some providers draw round a logo is left out as it is drawn: nothing loads twice.
                transform = remember(logoUrl) {
                    { state: AsyncImagePainter.State ->
                        val loadedNow = state as? AsyncImagePainter.State.Success
                        loadedNow?.copy(painter = CroppedLogo(loadedNow.painter, crop)) ?: state
                    }
                },
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            hasCome = true
                            val url = logoUrl
                            if (url != null && !logoInk.containsKey(url)) {
                                pending = (state.result.image as? BitmapImage)?.bitmap?.takeIf { canBeRead(it.config) }
                            }
                        }
                        is AsyncImagePainter.State.Error -> {
                            hasFailed = true
                            // A file gone from the folder of logos gives way to the channel's usual logo.
                            logoUrl?.let(EpgLogoStore::onLogoFailed)
                        }
                        else -> Unit
                    }
                },
            )
        } else {
            fallback()
        }
    }
}

private fun logoRequest(context: PlatformContext, logoUrl: String?): ImageRequest {
    // Decoded at the size it is drawn at (a channel logo can be a 1000 px picture): a bitmap that big
    // costs a slow decode, a slow upload to the GPU and memory, which is what made a fast scroll stutter.
    // A logo already measured goes to the GPU once (a hardware bitmap) instead of being uploaded from
    // memory every time a row is drawn; only a logo seen for the first time stays readable for measuring.
    val measured = logoUrl != null && logoInk.containsKey(logoUrl)
    return ImageRequest.Builder(context).data(logoUrl).allowHardware(measured)
        .size(coil3.size.Size(LogoDecodePx, LogoDecodePx))
        .precision(coil3.size.Precision.INEXACT)
        // No fade per logo: a fast scroll brought a dozen fades at once, each one redrawing its row for
        // every frame of it, all while the list moved. The grey placeholder already softens the change.
        .crossfade(false)
        .build()
}

/** The ink of a logo just loaded, and its white frame; both are remembered. */
private suspend fun measureLogo(url: String, bitmap: Bitmap): Int {
    val (measured, framed) = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled) LOGO_INK_NONE to null else bitmap.measureInk() to bitmap.framed()
    }
    // One int per logo, but a catalog can hold six figures of them. Start over rather than grow
    // without limit; re-measuring a logo the user scrolls back to costs a fraction of a frame.
    if (logoInk.size > MAX_MEASURED_LOGOS) {
        logoInk.clear()
        logoCrops.clear()
    }
    if (framed != null) logoCrops[url] = framed
    logoInk[url] = measured
    return measured
}

/** What goes under a logo of this [ink] that would not be seen on a surface as light as [surface]; null for none. */
private fun logoPlate(ink: Int, surface: Float): Color? {
    val isLost = ink != LOGO_INK_NONE && contrastRatio(Color(ink).luminance(), surface) < MIN_CONTRAST
    return if (isLost) (if (surface < 0.5f) LightPlate else DarkPlate) else null
}

/**
 * A logo as [ChannelLogoTile] shows it, for rows that are drawn and have no node for each of their parts. No [painter]
 * where the channel has no logo or it could not be loaded.
 */
internal class LogoPicture(val painter: Painter? = null, private val ink: Int = LOGO_INK_NONE) {
    fun plate(surface: Float): Color? = logoPlate(ink, surface)

    companion object {
        suspend fun load(context: PlatformContext, url: String): LogoPicture {
            val result = SingletonImageLoader.get(context).execute(logoRequest(context, url))
            if (result !is SuccessResult) {
                // A file gone from the folder of logos gives way to the channel's usual logo.
                EpgLogoStore.onLogoFailed(url)
                return LogoPicture()
            }
            val bitmap = (result.image as? BitmapImage)?.bitmap?.takeIf { canBeRead(it.config) }
            if (bitmap != null && !logoInk.containsKey(url)) measureLogo(url, bitmap)
            val painter = CroppedLogo(result.image.asPainter(context), mutableStateOf(logoCrops[url]))
            return LogoPicture(painter, logoInk[url] ?: LOGO_INK_NONE)
        }
    }
}

/** The side, in pixels, a logo is decoded to: more than a row or a tile ever shows. */
private const val LogoDecodePx = 160

/** Mean ink colour per logo URL, measured once per app run. [LOGO_INK_NONE] means "leave it alone". */
private val logoInk = ConcurrentHashMap<String, Int>()

/** The logos drawn inside a white field, and where in it; kept as long as [logoInk]. */
private val logoCrops = ConcurrentHashMap<String, LogoCrop>()

/**
 * A logo asked for as a measured one lies in the memory of the GPU, and its pixels cannot be read: that is an error
 * that closes the app. It comes to be measured when the memory of measured logos was emptied while it was loading.
 */
internal fun canBeRead(config: Bitmap.Config?): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || config != Bitmap.Config.HARDWARE

private fun Bitmap.framed(): LogoCrop? {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    return whiteFrame(pixels, width, height)
}

/** A logo that needs no treatment: fully opaque artwork, or one with nothing to measure. */
private const val LOGO_INK_NONE = 0

/** Below this contrast ratio between the logo's ink and the surface behind it, the logo gets a plate. */
private const val MIN_CONTRAST = 3f

/** Upper bound on the ink cache, so a very large catalog cannot grow it without limit. */
private const val MAX_MEASURED_LOGOS = 4096

// Off-white: a pure-white plate glares on a TV in a dark room. The dark one is a soft slate, enough for a white
// logo on a light screen; near black it read as a black square around the logo.
private val LightPlate = Color(0xFFEDF1F5)
private const val DARK_PLATE = 0xFF56616F
private val DarkPlate = Color(DARK_PLATE)

/**
 * The logo's mean colour, weighted by alpha so the transparent surround does not drag every logo
 * towards black. Returns [LOGO_INK_NONE] for artwork that is essentially opaque — such a logo brings
 * its own background and is already readable on any surface.
 */
private fun Bitmap.measureInk(): Int {
    // Cap the work at a 48x48 grid however big the source is; a logo's ink does not need more.
    val stepX = max(1, width / 48)
    val stepY = max(1, height / 48)
    var samples = 0
    var opaque = 0
    var alphaSum = 0.0
    var r = 0.0
    var g = 0.0
    var b = 0.0
    var y = 0
    while (y < height) {
        var x = 0
        while (x < width) {
            val pixel = getPixel(x, y)
            val alpha = (pixel ushr 24) and 0xFF
            samples++
            if (alpha > 240) opaque++
            if (alpha > 0) {
                alphaSum += alpha.toDouble()
                r += ((pixel shr 16) and 0xFF).toDouble() * alpha
                g += ((pixel shr 8) and 0xFF).toDouble() * alpha
                b += (pixel and 0xFF).toDouble() * alpha
            }
            x += stepX
        }
        y += stepY
    }
    if (samples == 0 || alphaSum == 0.0 || opaque > samples * 0.9) return LOGO_INK_NONE
    return android.graphics.Color.rgb(
        (r / alphaSum).toInt().coerceIn(0, 255),
        (g / alphaSum).toInt().coerceIn(0, 255),
        (b / alphaSum).toInt().coerceIn(0, 255),
    )
}

/** WCAG contrast ratio between two relative luminances, 1.0 (identical) to 21.0 (black on white). */
private fun contrastRatio(a: Float, b: Float): Float {
    val lighter = max(a, b)
    val darker = if (lighter == a) b else a
    return (lighter + 0.05f) / (darker + 0.05f)
}
