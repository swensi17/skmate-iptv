package tv.own.owntv.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp

/**
 * Room for type that follows the font size (the app's own and Android's). A box measured in design pixels keeps its
 * size whatever the type does, so large type was cut by its own frame: a tag's outline ran through the letters, a
 * card lost its last line, a clock ended in dots. At 100 % every answer here is exactly the design's own size.
 */
object TextRoom {
    /** The height, in design pixels, of a box drawn [base] high around [lines] of type of these sizes. */
    fun height(base: Float, lines: List<Float>, fontScale: Float): Float {
        if (fontScale <= 1f) return base
        val needed = needed(lines)
        // What the design leaves around the type: the padding and the gaps between the lines.
        val around = (base - needed).coerceIn(0f, AROUND)
        return maxOf(base, needed * fontScale + around)
    }

    /** What [lines] of type need over their height at 100 %, in design pixels. */
    fun extra(lines: List<Float>, fontScale: Float): Float =
        if (fontScale <= 1f) 0f else needed(lines) * (fontScale - 1f)

    /** How an icon beside type follows it, both ways, within what still reads as an icon. */
    fun icon(fontScale: Float): Float = fontScale.coerceIn(ICON_MIN, ICON_MAX)

    private fun needed(lines: List<Float>): Float =
        lines.sumOf { (maxOf(it, SMALLEST) * LINE).toDouble() }.toFloat()

    /** No Stage type is drawn smaller than this. */
    private const val SMALLEST = 16f
    private const val LINE = 1.3f
    private const val AROUND = 16f
    private const val ICON_MIN = 0.75f
    private const val ICON_MAX = 2f
}

/** [base] high, or as much more as [line] and the lines under it need at this font size. */
@Composable
@ReadOnlyComposable
fun roomFor(
    base: Dp,
    line: TextUnit,
    second: TextUnit = TextUnit.Unspecified,
    third: TextUnit = TextUnit.Unspecified,
): Dp {
    val scale = LocalDensity.current.fontScale
    return if (scale <= 1f) base else TextRoom.height(base / 1.mpx, designSizes(line, second, third), scale).mpx
}

/** An icon beside type, growing and shrinking with it. */
@Composable
@ReadOnlyComposable
fun textIcon(size: Dp): Dp = size * TextRoom.icon(LocalDensity.current.fontScale)

/** What a box holding more than type (a logo, a bar) grows by, so its lines of these sizes keep their place. */
@Composable
@ReadOnlyComposable
fun textExtra(
    line: TextUnit,
    second: TextUnit = TextUnit.Unspecified,
    third: TextUnit = TextUnit.Unspecified,
): Dp = TextRoom.extra(designSizes(line, second, third), LocalDensity.current.fontScale).mpx

private fun designSizes(line: TextUnit, second: TextUnit, third: TextUnit): List<Float> =
    listOf(line, second, third).filter { it.isSpecified }.map { it.value / 1.mpxSp.value }
