package tv.own.owntv.player

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Zoom/aspect sizing shared by both video surfaces: [MpvVideoSurface] (mpv / VOD / Live-on-mpv) and
 * [ExoPreviewSurface] (ExoPlayer live preview + promoted full-screen). The video engine always fills its
 * surface edge-to-edge, so zoom / letterbox / crop is done entirely by **sizing the surface view itself**
 * inside a clipped black box (the approach ExoPlayer/YouTube use). Identical math for both engines ⇒
 * identical zoom behavior whether a Live channel plays on ExoPlayer or mpv.
 *
 * Must be called inside a [androidx.compose.foundation.layout.BoxWithConstraints] scope so the caller can
 * pass the incoming [maxWidth]/[maxHeight] (the on-screen container).
 *
 * - [aspect] is the video's display aspect ratio (w/h, PAR-corrected). null/≤0 ⇒ no dimensions yet, see [pictureBox].
 * - [videoSize] is the video's native pixel (w, h); used only by ORIGINAL (1:1) to render at true size.
 */
internal const val ZOOM_CROP_FACTOR = 1.2f

/** 135%: cuts the bars some channels send inside their picture, as on the TV web apps and the computer. */
internal const val ZOOM_135_FACTOR = 1.35f

/** A picture narrower than this part of the app's window stands in a small one: the preview, the docked player. */
private const val FULL_PART = 0.85f

/**
 * In a small window the picture is shown whole: cut there, too little of it is left to see. The zoom is for the full
 * screen.
 */
internal fun ZoomMode.inWindow(width: Float, screen: Float): ZoomMode {
    val isCut = this == ZoomMode.FILL || this == ZoomMode.SCALE_135 || this == ZoomMode.ORIGINAL
    return if (isCut && screen > 0f && width < screen * FULL_PART) ZoomMode.FIT else this
}

/** The name of the mode. Given an argument it does not use, so that "135%%" is formatted into one percent sign. */
@Composable
internal fun ZoomMode.label(): String = stringResource(labelRes, name)

/** How large the picture stands in its window; larger than the window is cut by it. */
internal data class PictureBox(val width: Float, val height: Float)

/**
 * The picture's box in a window of [width] x [height]; null fills the window. A stream may never say its size
 * ([aspect]): a shape chosen by its numbers does not need it, and the enlarged ones take the window's own.
 */
internal fun ZoomMode.pictureBox(aspect: Float?, width: Float, height: Float): PictureBox? {
    if (width <= 0f || height <= 0f) return null
    val own = aspect?.takeIf { it > 0f && it.isFinite() }
    return when (this) {
        ZoomMode.STRETCH -> null
        ZoomMode.FORCE_16_9 -> whole(WIDE_TV, width, height)
        ZoomMode.FORCE_4_3 -> whole(OLD_TV, width, height)
        ZoomMode.FORCE_239 -> whole(CINEMA_SCOPE, width, height)
        // TV-style crop: always visible, even when the video's shape is the window's already.
        ZoomMode.FILL -> whole(own ?: (width / height), width, height).times(ZOOM_CROP_FACTOR)
        ZoomMode.SCALE_135 -> whole(own ?: (width / height), width, height).times(ZOOM_135_FACTOR)
        ZoomMode.FIT, ZoomMode.ORIGINAL -> own?.let { whole(it, width, height) }
    }
}

/** The largest box of this shape that stands whole in the window. */
private fun whole(aspect: Float, width: Float, height: Float): PictureBox =
    if (aspect >= width / height) PictureBox(width, width / aspect) else PictureBox(height * aspect, height)

private fun PictureBox.times(factor: Float) = PictureBox(width * factor, height * factor)

@Composable
fun Modifier.videoZoom(
    zoom: ZoomMode,
    aspect: Float?,
    videoSize: Pair<Int, Int>?,
    maxWidth: Dp,
    maxHeight: Dp,
): Modifier {
    val density = LocalDensity.current
    val screen = LocalWindowInfo.current.containerSize.width.toFloat()
    val shown = zoom.inWindow(with(density) { maxWidth.toPx() }, screen)
    val pixels = videoSize?.takeIf { shown == ZoomMode.ORIGINAL && it.first > 0 && it.second > 0 }
    // requiredSize, not size: a cut picture is larger than its window, and a plain size is held to the window's. The
    // parent's clipToBounds() does the cutting.
    val box = shown.pictureBox(aspect, maxWidth.value, maxHeight.value)
    return when {
        pixels != null -> with(density) { requiredSize(pixels.first.toDp(), pixels.second.toDp()) }
        box != null -> requiredSize(box.width.dp, box.height.dp)
        else -> fillMaxSize()
    }
}

private const val WIDE_TV = 16f / 9f
private const val OLD_TV = 4f / 3f

/** The cinema wide screen, 2.39:1. */
internal const val CINEMA_SCOPE = 2.39f
