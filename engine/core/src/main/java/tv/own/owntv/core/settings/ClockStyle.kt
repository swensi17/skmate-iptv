package tv.own.owntv.core.settings

/**
 * The player clock's look. Each field is an index into its list of choices:
 * size small / medium / large, weight regular / bold, background none / dark / light / blue,
 * colour white / yellow / light blue (on the light background the digits are always dark).
 */
data class ClockStyle(
    val size: Int,
    val weight: Int,
    val background: Int,
    val color: Int,
    /** How see-through the background is: an index into [TRANSPARENCY_PCT]. */
    val transparency: Int = DEFAULT_TRANSPARENCY,
    /** Where it stands: 0 top right, 1 top left, 2 bottom right, 3 bottom left. */
    val position: Int = 0,
) {
    companion object {
        val DEFAULT = ClockStyle(size = 1, weight = 1, background = 1, color = 0)
        const val BG_LIGHT = 2
        val TRANSPARENCY_PCT = listOf(0, 25, 50, 75)
        const val DEFAULT_TRANSPARENCY = 1
    }
}

/**
 * Where the clock and the date of the player's channel info stand. The numbers are those of [ClockStyle.position],
 * without the bottom left corner: the channel's logo and name are there.
 */
object InfoClockPlace {
    const val TOP_RIGHT = 0
    const val TOP_LEFT = 1

    /** Over the right end of the channel info, never on it. */
    const val BOTTOM_RIGHT = 2
    val ALL = listOf(TOP_RIGHT, TOP_LEFT, BOTTOM_RIGHT)

    fun of(stored: Int?): Int = stored?.takeIf { it in ALL } ?: TOP_RIGHT
}
