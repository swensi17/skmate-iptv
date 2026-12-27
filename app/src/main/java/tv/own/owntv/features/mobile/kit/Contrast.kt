package tv.own.owntv.features.mobile.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

/** As the accessibility rules count it: 1 for the same colour, 21 for black on white. */
internal fun contrast(a: Color, b: Color): Float {
    val one = a.luminance() + FLARE
    val two = b.luminance() + FLARE
    return if (one > two) one / two else two / one
}

/** Black or white, whichever is read better on [ground]. */
internal fun inkOn(ground: Color): Color =
    if (contrast(Color.Black, ground) >= contrast(Color.White, ground)) Color.Black else Color.White

/** [wanted] where it can be read on [ground], else black or white. */
internal fun readableOn(ground: Color, wanted: Color): Color =
    if (contrast(wanted.compositeOver(ground), ground) >= READABLE) wanted else inkOn(ground)

private const val FLARE = 0.05f
private const val READABLE = 4.5f
