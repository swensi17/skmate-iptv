package tv.own.owntv.features.live

/**
 * A channel row's height is set in design pixels while its type also follows the font size (the app's and
 * Android's), so large type ran the name, the programme and the progress line into each other. All sizes
 * here are design pixels; [fontScale] is the density's.
 */
internal object ChannelRowFit {
    /** A row's lines: [scale] shrinks their type, [programme] says whether the second line is drawn. */
    data class Fit(val scale: Float, val programme: Boolean)

    /** What the name, the programme and its line need. */
    fun needed(name: Int, programme: Int?, scale: Float, fontScale: Float): Float {
        fun line(size: Int) = maxOf(size * scale, SMALLEST) * fontScale * LINE_HEIGHT
        return line(name) + if (programme == null) 0f else line(programme) + PROGRESS_ROOM
    }

    /** The usual row, grown when the type no longer fits it. */
    fun height(base: Int, name: Int, programme: Int, fontScale: Float): Float =
        maxOf(base.toFloat(), needed(name, programme, 1f, fontScale) + ROW_PADDING)

    /**
     * A row of a set [height] (so many channels on screen): the type shrinks until both lines fit, and when even
     * the smallest does not, the programme goes and the name stands alone.
     */
    fun fit(height: Float, name: Int, programme: Int, wanted: Float, fontScale: Float): Fit {
        fun shrunk(second: Int?, floor: Float): Float? {
            var scale = wanted
            while (needed(name, second, scale, fontScale) > height && scale - STEP >= floor) scale -= STEP
            return scale.takeIf { needed(name, second, it, fontScale) <= height }
        }
        if (wanted >= PROGRAMME_MIN_SCALE) {
            shrunk(programme, PROGRAMME_MIN_SCALE)?.let { return Fit(it, programme = true) }
        }
        return Fit(shrunk(null, MIN_SCALE) ?: MIN_SCALE, programme = false)
    }

    /**
     * The room a name leaves for the archive tag in the row's corner: the tag's own width, less the [taken] pixels
     * between the name's end and the row's edge. The whole tag used to be left free on top of those, and in the
     * list narrowed by the categories two dots remained of the name.
     */
    fun archiveRoom(label: String, clock: Boolean, taken: Int, fontScale: Float): Int =
        (tagWidth(label, clock, fontScale).coerceAtMost(TAG_LONGEST) - taken).coerceAtLeast(0)

    /** The tag with its clock and this [label] would lie over the name's end: only the days are written then. */
    fun tagTooLong(label: String, fontScale: Float): Boolean = tagWidth(label, clock = true, fontScale) > TAG_LONGEST

    private fun tagWidth(label: String, clock: Boolean, fontScale: Float): Int {
        val letters = label.sumOf { if (it.code >= WIDE_LETTERS) TAG_WIDE_LETTER else TAG_LETTER } * fontScale
        return TAG_SIDES + (if (clock) (TAG_CLOCK * maxOf(1f, fontScale)).toInt() else 0) + letters.toInt()
    }

    /** The tag's paddings with a small gap before it, its clock, and one letter of its type. */
    private const val TAG_SIDES = 28
    private const val TAG_CLOCK = 26
    private const val TAG_LETTER = 9
    private const val TAG_WIDE_LETTER = 14
    private const val WIDE_LETTERS = 0x1100

    /** A tag longer than this lies over the name's end rather than taking the name away. */
    private const val TAG_LONGEST = 206

    /** No Stage type is drawn smaller than this. */
    private const val SMALLEST = 16f
    private const val LINE_HEIGHT = 1.25f

    /** The gap over the programme, and the progress line with its own gap. */
    private const val PROGRESS_ROOM = 14f
    private const val ROW_PADDING = 6f
    private const val STEP = 0.05f
    private const val PROGRAMME_MIN_SCALE = 0.7f
    private const val MIN_SCALE = 0.45f
}
