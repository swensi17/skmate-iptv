package tv.own.owntv.ui.stage

/** A stretch of a list from [top] to [bottom], in pixels of the list's own window. */
internal data class Strip(val top: Float, val bottom: Float) {
    fun crosses(line: Float): Boolean = top < line - SLACK && bottom > line + SLACK

    fun overlaps(other: Strip): Boolean = top < other.bottom - SLACK && bottom > other.top + SLACK

    private companion object {
        /** Rounding of a row's height is not a cut. */
        const val SLACK = 1f
    }
}

/**
 * What a resting list draws of its window: only rows that are in it whole. One that sticks out at the bottom or the
 * top is left out until the list moves on to it; one that holds the cursor ([kept]) never is. With no whole row in
 * sight all of it is drawn where the rows are all there is ([alone]); beside a picture the cut line just waits.
 */
internal fun wholeWindow(
    height: Float,
    rows: List<Strip>,
    kept: List<Strip> = emptyList(),
    alone: Boolean = true,
): Strip {
    val all = Strip(0f, height)
    val loose = rows.filter { row -> row.bottom - row.top < height && kept.none(row::overlaps) }
    val window = Strip(
        top = settle(0f) { line -> loose.filter { it.crosses(line) }.maxOfOrNull { it.bottom } },
        bottom = settle(height) { line -> loose.filter { it.crosses(line) }.minOfOrNull { it.top } },
    )
    val shown = !alone ||
        rows.any { it.top >= window.top - 1f && it.bottom <= window.bottom + 1f && it.bottom > it.top }
    return if (shown && window.bottom > window.top) window else all
}

/** Moves a line out of the row it crosses, and again while it crosses another beside it. */
private fun settle(from: Float, next: (Float) -> Float?): Float {
    var line = from
    repeat(MOST_BESIDE) { line = next(line) ?: return line }
    return line
}

private const val MOST_BESIDE = 8
