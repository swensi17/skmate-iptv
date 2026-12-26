package tv.own.owntv.features.mobile.kit

import kotlin.math.floor
import kotlin.math.max

/** Half a pixel here and there is rounding, not a cut. */
private const val SLACK_PX = 1.5f
private const val HALF = 0.5f

/** Where a row lies in the window of its list, along the way it scrolls: 0 is the window's near edge. */
internal data class RowSpan(val start: Float, val size: Float) {
    val end: Float get() = start + size

    /** In sight, but not all of it. A row larger than the window can only be seen in parts, so it never counts. */
    fun isCut(window: Float): Boolean =
        size > 0f && size <= window + SLACK_PX && (start < -SLACK_PX || end > window + SLACK_PX)

    fun crossesStart(window: Float): Boolean = isCut(window) && start < 0f && end > SLACK_PX
}

/**
 * How far to scroll so that the list rests on the edge of a row: to the nearer edge of the one cut at the start.
 * At its [end] the list stays: any step back would cut the last row, and it could never be reached.
 */
internal fun List<RowSpan>.restBy(window: Float, end: Boolean = false): Float {
    val cut = filter { !end && it.crossesStart(window) }.minByOrNull { it.start } ?: return 0f
    return if (-cut.start > cut.size * HALF) cut.end else cut.start
}

/** From the first whole row in sight to the last one, null when there is none. The ground goes no further. */
internal fun List<RowSpan>.wholeIn(window: Float): RowSpan? {
    val whole = filter { !it.isCut(window) && it.size > 0f && it.end > SLACK_PX && it.start < window - SLACK_PX }
    if (whole.isEmpty()) return null
    val start = whole.minOf { it.start }
    return RowSpan(start, whole.maxOf { it.end } - start)
}

/**
 * The part of a text to draw when it is longer than its window: from the first whole line to the last one, in
 * the text's own coordinates. [bottoms] are the lower edges of its lines, [start] is where the text begins.
 */
internal fun wholeLines(bottoms: List<Float>, start: Float, window: Float): ClosedFloatingPointRange<Float> {
    val from = -start - SLACK_PX
    val to = window - start + SLACK_PX
    var top = Float.NaN
    var bottom = 0f
    bottoms.forEachIndexed { i, end ->
        val begin = if (i == 0) 0f else bottoms[i - 1]
        if (begin >= from && end <= to) {
            if (top.isNaN()) top = begin
            bottom = end
        }
    }
    return if (top.isNaN()) 0f..0f else top..bottom
}

/** How many posters stand in a row: enough for a whole one to fit the height there is. All in dp. */
internal fun posterColumns(width: Float, height: Float, text: Float, gap: Float): Int {
    fun cell(n: Int) = (width - gap * (n - 1)) / n
    var n = max(1, floor((width + gap) / (POSTER_MIN + gap)).toInt())
    while (cell(n) * POSTER_HEIGHT + text > height && cell(n + 1) >= POSTER_LEAST) n++
    return n
}

private const val POSTER_MIN = 104f
private const val POSTER_LEAST = 60f
private const val POSTER_HEIGHT = 1.5f
