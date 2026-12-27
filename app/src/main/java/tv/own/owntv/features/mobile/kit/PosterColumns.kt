package tv.own.owntv.features.mobile.kit

import kotlin.math.floor
import kotlin.math.max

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
