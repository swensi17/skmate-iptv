package tv.own.owntv.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import tv.own.owntv.features.shell.components.TvBoxPanelLight
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.LocalFocusFrame
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.PLATE_CONTRAST
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.isGrey
import tv.own.owntv.ui.theme.legibleOn
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent

/**
 * The frame round the focused item, over the content of an element that draws its focus itself; [StageSurface] has it
 * already. The viewer's own from Appearance, or else a thin one in [focusOutline]: the grey bar alone is next to
 * nothing on a light page. [usual] is the width of an element that has a frame of its own, [plain] the colour where
 * the viewer chose none. [lift]: a soft shadow under it as well, which the light look goes without.
 *
 * Not read-only: the compiler remembers the drawing below, and without a group of its own that took the place of what
 * the caller remembers.
 */
@Composable
fun Modifier.chosenFocusRing(
    focused: Boolean,
    radius: Dp = FocusCorner,
    plain: Color? = null,
    usual: Dp? = null,
    lift: Boolean = false,
): Modifier {
    val look = focusFrameLook(plain, usual)
    val shadow = lift && !DevicePerf.lite
    // There without focus too: a part that comes and goes between the others made the element lose the focus it had
    // just been given, and the cursor went to and fro.
    return drawWithContent {
        if (focused && shadow) drawFocusShadow(radius.toPx())
        drawContent()
        if (focused) drawInnerRing(look.color, look.width.toPx(), radius.toPx())
    }
}

/** The focus frame as the viewer has it. */
internal class FocusFrameLook(val color: Color, val width: Dp)

@Composable
internal fun focusFrameLook(plain: Color? = null, usual: Dp? = null): FocusFrameLook {
    val frame = LocalFocusFrame.current
    val palette = LocalStagePalette.current
    val accent = stageAccent.accent
    return FocusFrameLook(
        frame?.color ?: plain ?: if (frame == null) focusOutline(accent, palette) else usualFrame(accent),
        frame?.width ?: usual ?: OUTLINE_WIDTH.mpx,
    )
}

/** The frame's colour while the viewer chose the width alone: the accent, or dark where a grey one would not show. */
internal fun usualFrame(accent: Color): Color = if (accent.isGrey()) StagePalette.Light.text else accent

/** The focus frame of a viewer who chose none: the accent, or the ink for a grey one, at 3:1 to all it may lie on. */
internal fun focusOutline(accent: Color, palette: StagePalette): Color {
    val ink = if (!accent.isGrey()) accent else if (palette.isLight) palette.text else Color.White
    return focusGrounds(palette).fold(ink) { colour, ground -> colour.legibleOn(ground, PLATE_CONTRAST) }
}

/** What a focused item may lie on: the page, a window and, on a light theme, the side panels. */
internal fun focusGrounds(palette: StagePalette): List<Color> =
    if (palette.isLight) {
        listOf(palette.page, palette.glassOff, TvBoxPanelLight, LightFocusFill)
    } else {
        listOf(palette.page, palette.glassOff)
    }

/** Three flat plates, each wider and lower than the last: a soft edge without a blur. */
private fun DrawScope.drawFocusShadow(radius: Float) {
    for (step in SHADOW_STEPS downTo 1) {
        val out = step * SHADOW_SPREAD.mpx.toPx()
        drawRoundRect(
            Color.Black.copy(alpha = SHADOW_INK),
            topLeft = Offset(-out, -out + SHADOW_DROP.mpx.toPx()),
            size = Size(size.width + 2 * out, size.height + 2 * out),
            cornerRadius = CornerRadius(radius + out),
        )
    }
}

private const val OUTLINE_WIDTH = 3
private const val SHADOW_STEPS = 3
private const val SHADOW_SPREAD = 2
private const val SHADOW_DROP = 3
private const val SHADOW_INK = 0.08f
