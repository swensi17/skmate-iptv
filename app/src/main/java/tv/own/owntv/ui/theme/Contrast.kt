package tv.own.owntv.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** The contrast ratio of two opaque colours, 1 to 21. */
internal fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + CONTRAST_BASE
    val y = b.luminance() + CONTRAST_BASE
    return maxOf(x, y) / minOf(x, y)
}

/** This colour moved towards white or black only as far as it takes to be read on [ground], as in the Lite version. */
internal fun Color.legibleOn(ground: Color, least: Float = TEXT_CONTRAST): Color {
    val plain = ground.copy(alpha = 1f)
    val to = if (plain.luminance() > MIDDLE_LUMINANCE) Color.Black else Color.White
    return (0..LEGIBLE_STEPS).firstNotNullOfOrNull { step ->
        lerp(this, to, step.toFloat() / LEGIBLE_STEPS).takeIf { contrast(it, plain) >= least }
    } ?: to
}

/** An accent on a focused row's [bar]: itself where it reads there, else its live colour made to read. */
internal fun Color.onFocusBar(bar: Color): Color =
    takeIf { contrast(it, bar) >= TEXT_CONTRAST } ?: liveColour().legibleOn(bar)

/** The ink for bold words on a plate of this colour: white while it reads, dark on the lighter accents. */
internal fun Color.plateInk(): Color = if (contrast(Color.White, this) >= PLATE_CONTRAST) Color.White else PlateDarkInk

/** The live colour where the ground is not the page: on the light bar of a focused row, see [liveAccent]. */
internal val LocalLiveAccent = staticCompositionLocalOf<Color?> { null }

private val PlateDarkInk = Color(PLATE_DARK_INK)
private const val PLATE_DARK_INK = 0xFF16181D
private const val CONTRAST_BASE = 0.05f
private const val MIDDLE_LUMINANCE = 0.18f
private const val LEGIBLE_STEPS = 20
internal const val TEXT_CONTRAST = 4.5f
internal const val PLATE_CONTRAST = 3f
