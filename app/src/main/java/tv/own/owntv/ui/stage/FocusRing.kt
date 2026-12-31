package tv.own.owntv.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.theme.LocalFocusFrame
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.isGrey
import tv.own.owntv.ui.theme.stageAccent

/**
 * The frame chosen in Appearance, over the content of an element that draws its focus itself; [StageSurface] has it
 * already. Nothing is drawn while the viewer has chosen nothing, unless the element has a frame of its [usual] width.
 * [plain]: the colour where the viewer chose none.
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
): Modifier {
    val frame = LocalFocusFrame.current
    val width = (frame?.width ?: usual).takeIf { focused } ?: return this
    val color = frame?.color ?: plain ?: usualFrame(stageAccent.accent)
    return drawWithContent {
        drawContent()
        drawInnerRing(color, width.toPx(), radius.toPx())
    }
}

/** The frame's colour while the viewer chose the width alone: the accent, or dark where a grey one would not show. */
internal fun usualFrame(accent: Color): Color = if (accent.isGrey()) StagePalette.Light.text else accent
