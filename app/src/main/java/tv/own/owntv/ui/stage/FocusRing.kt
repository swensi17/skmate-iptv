package tv.own.owntv.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.theme.LocalFocusFrame
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.PLATE_CONTRAST
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.contrast
import tv.own.owntv.ui.theme.isGrey
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent

/**
 * The frame chosen in Appearance, over the content of an element that draws its focus itself; [StageSurface] has it
 * already. Nothing is drawn while the viewer has chosen nothing, unless the element has a frame of its [usual] width.
 * [plain]: the colour where the viewer chose none.
 */
@Composable
@ReadOnlyComposable
fun Modifier.chosenFocusRing(
    focused: Boolean,
    radius: Dp = FocusCorner,
    plain: Color? = null,
    usual: Dp? = null,
): Modifier {
    val frame = LocalFocusFrame.current
    val width = frame?.width ?: usual ?: return this
    val color = frame?.color ?: plain ?: usualFrame(stageAccent.accent)
    // There without focus too: a part that comes and goes between the others made the element lose the focus it had
    // just been given, and the cursor went to and fro.
    return drawWithContent {
        drawContent()
        if (focused) drawInnerRing(color, width.toPx(), radius.toPx())
    }
}

/** [chosenFocusRing] of a text or a face that only darkens a little under the cursor: a light page frames it always. */
@Composable
@ReadOnlyComposable
internal fun Modifier.heldFocusRing(focused: Boolean, radius: Dp = FocusCorner): Modifier = chosenFocusRing(
    focused, radius, plain = StageColors.Text, usual = HELD_RING.mpx.takeIf { LocalStagePalette.current.isLight },
)

/**
 * The frame's colour while the viewer chose the width alone: the accent, or a grey that shows both on the [bar] and on
 * the page round it.
 */
internal fun usualFrame(accent: Color, bar: Color = SheetFocusFill): Color = when {
    !accent.isGrey() -> accent
    contrast(StagePalette.Light.text, bar) >= PLATE_CONTRAST -> StagePalette.Light.text
    else -> StagePalette.Light.dim
}

private const val HELD_RING = 3
