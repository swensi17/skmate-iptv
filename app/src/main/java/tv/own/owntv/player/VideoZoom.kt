package tv.own.owntv.player

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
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
 * - [aspect] is the video's display aspect ratio (w/h, PAR-corrected). null/≤0 ⇒ no dimensions yet → fill.
 * - [videoSize] is the video's native pixel (w, h); used only by ORIGINAL (1:1) to render at true size.
 */
private const val ZOOM_CROP_FACTOR = 1.2f

/** 135%: cuts the bars some channels send inside their picture, as on the TV web apps and the computer. */
private const val ZOOM_135_FACTOR = 1.35f

/** A picture narrower than this part of the app's window stands in a small one: the preview, the docked player. */
private const val FULL_PART = 0.85f

/**
 * In a small window the picture is shown whole. The video lies under the app's own pictures, and the parts the zoom
 * cuts off came through them all over the screen: under the settings, the menus and the channel list.
 */
internal fun ZoomMode.inWindow(width: Float, screen: Float): ZoomMode {
    val isCut = this == ZoomMode.FILL || this == ZoomMode.SCALE_135 || this == ZoomMode.ORIGINAL
    return if (isCut && screen > 0f && width < screen * FULL_PART) ZoomMode.FIT else this
}

/** The name of the mode. Given an argument it does not use, so that "135%%" is formatted into one percent sign. */
@Composable
internal fun ZoomMode.label(): String = stringResource(labelRes, name)

@Composable
fun Modifier.videoZoom(
    zoom: ZoomMode,
    aspect: Float?,
    videoSize: Pair<Int, Int>?,
    maxWidth: Dp,
    maxHeight: Dp,
): Modifier {
    if (aspect == null || aspect <= 0f) {
        // No video dimensions yet — just fill the slot.
        return fillMaxSize()
    }
    val cw = maxWidth
    val ch = maxHeight
    val containerAspect = cw.value / ch.value
    val screen = LocalWindowInfo.current.containerSize.width.toFloat()
    val shown = zoom.inWindow(with(LocalDensity.current) { cw.toPx() }, screen)
    return when (shown) {
        ZoomMode.STRETCH -> fillMaxSize()
        ZoomMode.ORIGINAL -> {
            val vs = videoSize
            if (vs != null && vs.first > 0 && vs.second > 0) {
                // requiredSize (not size): native pixel dims can exceed the container (e.g. a 4K frame on
                // a smaller output), and a plain size()/width()/height() modifier is clamped back down to
                // the incoming BoxWithConstraints max — it can shrink a box but never grow one past the
                // container. requiredSize ignores that ceiling so the view genuinely overflows and the
                // parent's clipToBounds() does the cropping.
                val density = LocalDensity.current
                with(density) { requiredSize(vs.first.toDp(), vs.second.toDp()) }
            } else {
                aspectRatio(aspect)
            }
        }
        ZoomMode.FILL, ZoomMode.SCALE_135 -> {
            // TV-style "zoom/crop": take the letterboxed FIT box, then scale it up by a fixed factor so
            // it overflows the container on every side; the parent's clipToBounds() crops the excess.
            // Always visible, even when the video's native aspect already matches the container's (unlike
            // a plain aspect-correct "cover", which is a no-op in that case). requiredWidth/Height (not
            // width/height): the whole point is to exceed the container, and plain width()/height() get
            // silently clamped back to the incoming max constraint.
            val fitWidthDriven = aspect >= containerAspect
            val fitW = if (fitWidthDriven) cw.value else ch.value * aspect
            val fitH = if (fitWidthDriven) cw.value / aspect else ch.value
            val factor = if (shown == ZoomMode.FILL) ZOOM_CROP_FACTOR else ZOOM_135_FACTOR
            requiredWidth((fitW * factor).dp).requiredHeight((fitH * factor).dp)
        }
        else -> {
            // Target box aspect for the view; the surface stretches to fill it.
            val targetAspect = when (shown) {
                ZoomMode.FORCE_16_9 -> 16f / 9f
                ZoomMode.FORCE_4_3 -> 4f / 3f
                ZoomMode.FORCE_239 -> CINEMA_SCOPE
                else -> aspect // FIT keeps the video aspect
            }
            // contain: largest box of targetAspect fitting inside the container.
            val widthDriven = targetAspect >= containerAspect
            if (widthDriven) {
                width(cw).height((cw.value / targetAspect).dp)
            } else {
                height(ch).width((ch.value * targetAspect).dp)
            }
        }
    }
}

/** The cinema wide screen, 2.39:1. */
private const val CINEMA_SCOPE = 2.39f
