@file:Suppress("FunctionNaming", "MagicNumber")

package tv.own.owntv.features.kino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import tv.own.owntv.R
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

/**
 * How the place of a film among the ten stands beside its poster: [size] is of the figure, [left] and [top] its corner,
 * [back] how far up and to the side its pale copy stands behind it. The poster hides less than a half of the figure.
 */
@Immutable
internal class PlaceLook(
    val size: Dp,
    val left: Dp,
    val top: Dp,
    val back: Dp,
    /** For the first of the ten, for the most of them, and for the tenth. */
    private val rooms: List<Dp>,
) {
    /** The room before the poster: a narrow and a wide number take their own, so all the ten stand evenly. */
    fun room(number: Int): Dp = when {
        number == 1 -> rooms.first()
        number < TWO_FIGURES -> rooms[1]
        else -> rooms.last()
    }
}

/** On the TV, on the design's 1920. */
internal val TvPlace: PlaceLook
    get() = PlaceLook(304.mpx, 6.mpx, 56.mpx, 14.mpx, rooms = listOf(82.mpx, 116.mpx, 222.mpx))

/** The figures alone, wide and heavy. */
private val PlacesFamily = FontFamily(Font(R.font.skmate_places))

/** The [number] behind the poster. It is a picture more than a word: its size does not follow the size of the text. */
@Composable
internal fun Modifier.kinoPlace(number: Int, look: PlaceLook): Modifier {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val figure = remember(number, look.size, density) {
        val tight = if (number >= TWO_FIGURES) PAIR.em else 0.em
        val size = with(density) { look.size.toSp() }
        val style = TextStyle(fontFamily = PlacesFamily, fontSize = size, letterSpacing = tight)
        measurer.measure(number.toString(), style)
    }
    val ink = StageColors.Text
    return drawBehind {
        val left = look.left.toPx()
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - left - figure.size.width else left
        val y = look.top.toPx() + look.size.toPx() * FIGURE_TALL - figure.firstBaseline
        val back = look.back.toPx()
        drawText(figure, ink.copy(alpha = BEHIND), Offset(x - back, y - back))
        drawText(figure, ink.copy(alpha = FRONT), Offset(x, y))
    }
}

private const val TWO_FIGURES = 10

/** The figures of "10" stand closer. */
private const val PAIR = -0.08f

/** From the foot of a figure to its top, a share of its size. */
private const val FIGURE_TALL = 0.75f
private const val FRONT = 0.95f
private const val BEHIND = 0.3f
