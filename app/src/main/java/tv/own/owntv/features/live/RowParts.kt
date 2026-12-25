package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import tv.own.owntv.features.shell.components.ROW_LOGO_W
import tv.own.owntv.features.shell.components.TvBoxPanels
import tv.own.owntv.ui.theme.fontGrowth
import tv.own.owntv.ui.theme.mpx

/**
 * What stands before a channel's name in a row that has become narrow: beside the open categories, or in the guide
 * at a large font, the [number] and the [logo] left one dot of the name. The name comes first: the number goes,
 * and when that is not enough, the logo.
 */
internal data class RowParts(val number: Boolean = true, val logo: Boolean = true) {
    companion object {
        /** About six letters of a row's name at the usual font, in design pixels. */
        private const val LEAST_NAME = 84f

        /** [name] is what the name has with both parts drawn; the [number] gives back its width with its gap. */
        fun of(name: Float, number: Float, font: Float): RowParts {
            val least = LEAST_NAME * font
            return when {
                name >= least -> RowParts()
                name + number >= least -> RowParts(number = false)
                else -> RowParts(number = false, logo = false)
            }
        }
    }
}

/** What the rows of the list being drawn have room for; everything unless the list says otherwise. */
internal val LocalRowParts = compositionLocalOf { RowParts() }

/** What the channel rows of a list this [wide] have room for. */
@Composable
internal fun rowPartsFor(wide: Dp): RowParts {
    val font = fontGrowth()
    val number = ROW_NUMBER_WIDTH * font + ROW_GAP
    val logo = ROW_LOGO_W * TvBoxPanels.logoScale + ROW_GAP
    return RowParts.of(wide / 1.mpx - ROW_SIDES - number - logo - ROW_GAP - ROW_END_MIN, number, font)
}

/** What the guide's channel column this [wide] has room for, its numbers taking [numberWidth]. */
@Composable
internal fun guidePartsFor(wide: Dp, numberWidth: Dp, tag: Dp): RowParts {
    val number = numberWidth / 1.mpx + GUIDE_GAP
    val name = wide / 1.mpx - GUIDE_SIDES - number - GUIDE_LOGO - tag / 1.mpx
    return RowParts.of(name, number, fontGrowth())
}

internal const val ROW_NUMBER_WIDTH = 50
internal const val ROW_END_MIN = 48
private const val ROW_GAP = 18f
private const val ROW_SIDES = 40f
private const val GUIDE_GAP = 12f
private const val GUIDE_SIDES = 20f

/** The guide's logo with the gaps after it. */
private const val GUIDE_LOGO = 64f + 26f
