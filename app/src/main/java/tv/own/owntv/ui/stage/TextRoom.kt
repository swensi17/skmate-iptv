package tv.own.owntv.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.theme.mpx

/**
 * Room for type that follows the font size (the app's own and Android's). A box measured in design pixels keeps its
 * size whatever the type does, so large type was cut by its own frame: a tag's outline ran through the letters, a
 * card lost its last line, a clock ended in dots. At 100 % every answer here is exactly the design's own size.
 */
object TextRoom {
    /** The height, in design pixels, of a box drawn [base] high around [lines] of type of these sizes. */
    fun height(base: Float, lines: List<Float>, fontScale: Float): Float {
        if (fontScale <= 1f) return base
        val needed = lines.sumOf { (maxOf(it, SMALLEST) * LINE).toDouble() }.toFloat()
        // What the design leaves around the type: the padding and the gaps between the lines.
        val around = (base - needed).coerceIn(0f, AROUND)
        return maxOf(base, needed * fontScale + around)
    }

    /** What [lines] of type need over their height at 100 %, in design pixels. */
    fun extra(lines: List<Float>, fontScale: Float): Float =
        if (fontScale <= 1f) 0f else lines.sumOf { (maxOf(it, SMALLEST) * LINE).toDouble() }.toFloat() * (fontScale - 1f)

    /** How much wider a column of figures gets: it grows with the type, and is never narrower than designed. */
    fun wide(fontScale: Float): Float = maxOf(1f, fontScale)

    /** How an icon beside type follows it, both ways, within what still reads as an icon. */
    fun icon(fontScale: Float): Float = fontScale.coerceIn(ICON_MIN, ICON_MAX)

    /** No Stage type is drawn smaller than this. */
    private const val SMALLEST = 16f
    private const val LINE = 1.3f
    private const val AROUND = 16f
    private const val ICON_MIN = 0.75f
    private const val ICON_MAX = 2f
}

/** [base] design pixels high, or as much more as [lines] of type of these sizes need. */
@Composable
@ReadOnlyComposable
fun roomFor(base: Number, vararg lines: Number): Dp =
    TextRoom.height(base.toFloat(), lines.map { it.toFloat() }, LocalDensity.current.fontScale).mpx

/** [roomFor] for a height that is already a [Dp]. */
@Composable
@ReadOnlyComposable
fun roomFor(base: Dp, vararg lines: Number): Dp {
    val scale = LocalDensity.current.fontScale
    return if (scale <= 1f) base else TextRoom.height(base / 1.mpx, lines.map { it.toFloat() }, scale).mpx
}

/** A fixed column of figures ("12:45", "100 %") as wide as its type needs. */
@Composable
@ReadOnlyComposable
fun textWide(base: Dp): Dp = base * TextRoom.wide(LocalDensity.current.fontScale)

/** An icon beside type, growing and shrinking with it. */
@Composable
@ReadOnlyComposable
fun textIcon(size: Dp): Dp = size * TextRoom.icon(LocalDensity.current.fontScale)

/** What a box holding more than type (a logo, a bar) grows by, so its [lines] of these sizes keep their place. */
@Composable
@ReadOnlyComposable
fun textExtra(vararg lines: Number): Dp =
    TextRoom.extra(lines.map { it.toFloat() }, LocalDensity.current.fontScale).mpx
