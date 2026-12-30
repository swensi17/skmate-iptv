package tv.own.owntv.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.remember
import tv.own.owntv.core.theme.BackgroundStyle
import tv.own.owntv.ui.theme.GlassPositionElement
import tv.own.owntv.ui.theme.GlassPositionState
import tv.own.owntv.ui.theme.LocalBackground
import tv.own.owntv.ui.theme.LocalBlurredBackdrop
import tv.own.owntv.ui.theme.LocalGlass
import tv.own.owntv.ui.theme.drawBackdropSlice
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.drawEllipticalGlow
import tv.own.owntv.ui.theme.gradientWash
import tv.own.owntv.ui.theme.mpx

/*
 * What the Stage design is drawn with: rings, the page background and the panel.
 */

private fun roundRect(bounds: Rect, inflate: Float, radius: Float) = RoundRect(
    left = bounds.left - inflate, top = bounds.top - inflate,
    right = bounds.right + inflate, bottom = bounds.bottom + inflate,
    cornerRadius = CornerRadius((radius + inflate).coerceAtLeast(0f)),
)

/** Draws nothing: the screens are flat. It goes once the last file that asks for a shadow does without. */
@Suppress("UnusedParameter", "UnusedReceiverParameter", "LongParameterList")
fun DrawScope.drawBoxShadow(color: Color, blur: Float, radius: Float, dy: Float = 0f, spread: Float = 0f, bounds: Rect = size.toRect()) = Unit

/** CSS `box-shadow: 0 0 0 <width> <color>`: a solid ring just outside the element, starting at [inset] out. */
fun DrawScope.drawOuterRing(color: Color, width: Float, radius: Float, inset: Float = 0f) {
    val half = width / 2f
    val r = roundRect(size.toRect(), inset + half, radius)
    drawRoundRect(
        color = color,
        topLeft = Offset(r.left, r.top),
        size = Size(r.width, r.height),
        cornerRadius = r.topLeftCornerRadius,
        style = Stroke(width),
    )
}

/** CSS `box-shadow: inset 0 0 0 <width> <color>`: a ring inside the element's edge. */
fun DrawScope.drawInnerRing(color: Color, width: Float, radius: Float) {
    val half = width / 2f
    val r = roundRect(size.toRect(), -half, radius)
    drawRoundRect(
        color = color,
        topLeft = Offset(r.left, r.top),
        size = Size(r.width, r.height),
        cornerRadius = r.topLeftCornerRadius,
        style = Stroke(width),
    )
}

/**
 * The page behind a Stage screen (`.mine .bg`), following Glass & background:
 * - Stage colours: three soft lights over a dark 160° wash (the accent light is the switchable one);
 * - Plain: #070B0A, with Accent light a faint 7% accent light (today's Glass-off page);
 * - Picture: nothing here — MainActivity draws the picture under the whole app — except the Accent
 *   light, drawn over the picture (`wp-soft`).
 * Each light is a cached texture (see GradientTextures), never a brush. The 160° wash runs between
 * three near-black stops that differ by at most 5 per channel, so it is drawn as a vertical fade.
 */
@Composable
fun Modifier.stageBackground(accent: Color): Modifier {
    val bg = LocalBackground.current
    // `.mine.light .bg`: the same lights over paper (#F8FAF9 → #F1F5F3 → #EEF1F6); Plain is #F4F7F5.
    val isLight = LocalStagePalette.current.isLight
    return when {
        bg.showsPicture -> if (bg.accentLight) drawBehindLights { w, h ->
            light(accent, 0.22f, Offset(w * 0.08f, h * 0.04f), 900.mpx.toPx(), 620.mpx.toPx(), 0.62f)
        } else this
        bg.style == BackgroundStyle.PLAIN -> this
            .drawBehind { drawRect(if (isLight) Color(0xFFF4F7F5) else Color(0xFF070B0A)) }
            .then(if (bg.accentLight) Modifier.drawBehindLights { _, _ ->
                light(accent, if (isLight) 0.06f else 0.07f, Offset.Zero, 1200.mpx.toPx(), 700.mpx.toPx(), 0.60f)
            } else Modifier)
        isLight -> this
            .gradientWash(true, 0f to Color(0xFFF8FAF9), 0.55f to Color(0xFFF1F5F3), 1f to Color(0xFFEEF1F6))
            .drawBehindLights { w, h ->
                light(Color(255, 160, 120), 0.10f, Offset(w * 0.70f, h * 0.18f), 700.mpx.toPx(), 500.mpx.toPx(), 0.60f)
                light(Color(96, 120, 255), 0.10f, Offset(w, h), 1100.mpx.toPx(), 760.mpx.toPx(), 0.60f)
                if (bg.accentLight) light(accent, 0.15f, Offset(w * 0.08f, h * 0.04f), 900.mpx.toPx(), 620.mpx.toPx(), 0.62f)
            }
        else -> this
            .gradientWash(true, 0f to Color(0xFF0B1216), 0.55f to Color(0xFF06090B), 1f to Color(0xFF070A10))
            .drawBehindLights { w, h ->
                light(Color(255, 160, 120), 0.07f, Offset(w * 0.70f, h * 0.18f), 700.mpx.toPx(), 500.mpx.toPx(), 0.60f)
                light(Color(96, 120, 255), 0.16f, Offset(w, h), 1100.mpx.toPx(), 760.mpx.toPx(), 0.60f)
                if (bg.accentLight) light(accent, 0.20f, Offset(w * 0.08f, h * 0.04f), 900.mpx.toPx(), 620.mpx.toPx(), 0.62f)
            }
    }
}

private fun Modifier.drawBehindLights(lights: DrawScope.(Float, Float) -> Unit) = drawWithCache {
    onDrawBehind { lights(size.width, size.height) }
}

private fun DrawScope.light(color: Color, alpha: Float, center: Offset, rx: Float, ry: Float, end: Float) {
    if (tv.own.owntv.ui.theme.DevicePerf.lite) return
    drawEllipticalGlow(
        colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
        positions = listOf(0f, end),
        center = center,
        radiusX = rx,
        radiusY = ry,
    )
}

/**
 * The panel under the rail, sheets, menus, pills and cards: one even fill in a hairline, no light on its edge and no
 * shadow. With Glass on the fill is as dense as the viewer set it; over a picture of the viewer's own it lies on the
 * matching slice of that picture, blurred once when it was chosen. Without Glass it is solid.
 *
 * [overContent] is for what floats over words (the rail, menus and popups): these are never read through it.
 */
@Composable
fun Modifier.stageGlass(radius: Dp, overContent: Boolean = false): Modifier {
    val config = LocalGlass.current
    val on = config.enabled
    val palette = LocalStagePalette.current
    // Light glass is white 74% at the 56% default, so the flat opacity is lifted (0.3 + 0.8 x).
    val flat = if (palette.isLight) (0.3f + 0.8f * config.alpha).coerceIn(0f, 1f) else config.alpha
    val fill = if (on) palette.glassTint.copy(alpha = if (overContent) OPAQUE_OVER_CONTENT else flat) else palette.glassOff
    val line = panelLine()
    val blurred = if (on && LocalBackground.current.showsPicture) LocalBlurredBackdrop.current else null
    val frost = blurred?.frostFor(0.9f)
    val position = if (frost != null) remember { GlassPositionState() } else null
    return (if (position != null) this.then(GlassPositionElement(position)) else this).drawWithCache {
        val r = radius.toPx()
        val px = 1.mpx.toPx()
        val shape = Path().apply { addRoundRect(roundRect(size.toRect(), 0f, r)) }
        onDrawBehind {
            if (blurred != null && frost != null && position != null) {
                clipPath(shape) { drawBackdropSlice(blurred, frost, position.bounds) }
            }
            drawRoundRect(fill, cornerRadius = CornerRadius(r))
            drawInnerRing(line, px, r)
        }
    }
}

/** The hairline round a panel, which sets it off from what lies under it. */
@Composable
@ReadOnlyComposable
internal fun panelLine(): Color = LocalStagePalette.current.ink.copy(alpha = PANEL_LINE)

private const val PANEL_LINE = 0.16f

/**
 * The left wash a backdrop photo fades into the page with, at the dark theme's [darkStops] (position to
 * alpha). Light fades into the paper sooner (`.mine.light .fadeimg`: 0 → 25% at 30% → 100% at 62%), so a
 * dark title never sits on the middle of a photo.
 */
@Composable
fun Modifier.backdropLeftWash(vararg darkStops: Pair<Float, Float>): Modifier {
    val palette = LocalStagePalette.current
    val stops = if (palette.isLight) arrayOf(0f to 1f, 0.30f to 0.75f, 0.62f to 0f, 1f to 0f) else darkStops
    return gradientWash(false, *stops.map { (x, alpha) -> x to palette.wash.copy(alpha = alpha) }.toTypedArray())
}

/** Menus, popups and sheets over content stay solid: what lies behind them never shows through. */
private const val OPAQUE_OVER_CONTENT = 0.98f
