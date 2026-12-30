package tv.own.owntv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.roundToInt

/**
 * The [page] colour laid evenly over a whole picture, thin enough to see it and dense enough for words in [ink] to read
 * on any part of it, a white one and a black one alike. Never thinner than [least].
 */
internal fun veilOver(page: Color, ink: Color, least: Float): Color {
    for (dense in (least * PERCENT).roundToInt() until PERCENT) {
        val veil = page.copy(alpha = dense / PERCENT.toFloat())
        if (contrast(ink, worstUnder(veil, ink)) >= TEXT_CONTRAST) return veil
    }
    return page
}

/** The worst ground words in [ink] may find under a [veil]. */
internal fun worstUnder(veil: Color, ink: Color): Color =
    listOf(Color.White, Color.Black).map { veil.compositeOver(it) }.minBy { contrast(ink, it) }

/** [veilOver] worked out once for a theme. */
@Composable
internal fun pictureVeil(page: Color, ink: Color, least: Float): Color =
    remember(page, ink, least) { veilOver(page, ink, least) }

/** This colour as it reads on a picture under a [veil]; one that reads is left as it is. */
@Composable
internal fun Color.overPicture(veil: Color): Color {
    val ink = StageColors.Body
    return remember(this, veil, ink) { legibleOn(worstUnder(veil, ink)) }
}

/** The veil over the picture of Home, Films and Series is no thinner than this. */
internal const val LEAST_BACKDROP_VEIL = 0.6f
private const val PERCENT = 100
