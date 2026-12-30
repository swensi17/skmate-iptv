package tv.own.owntv.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The frame around the focused item as chosen in Appearance. [color] null: the viewer chose the width alone. */
data class FocusFrame(val color: Color?, val width: Dp)

/** Null while the viewer has changed neither the colour nor the width: focus then keeps the app's own look. */
val LocalFocusFrame = staticCompositionLocalOf<FocusFrame?> { null }

/** The offered ring widths in dp: thin, normal, thick, extra thick. */
@Suppress("MagicNumber")
val FocusBorderWidthChoices = listOf(1, 2, 4, 6)

/** The width of a viewer who never chose one. */
internal const val USUAL_FOCUS_WIDTH = 2

/** [highlight] is the saved hex, blank for the default. */
internal fun focusFrame(highlight: String, widthDp: Int): FocusFrame? {
    val color = parseAccentHex(highlight)
    if (color == null && widthDp == USUAL_FOCUS_WIDTH) return null
    return FocusFrame(color, widthDp.coerceIn(FocusBorderWidthChoices.first(), FocusBorderWidthChoices.last()).dp)
}
