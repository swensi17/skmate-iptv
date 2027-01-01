package tv.own.owntv.player

/** When the card of the next episode stands over a film, and how long is left to it. */
internal object NextOffer {
    private const val GOES_MS = 8_000L
    private const val STANDS_MS = 30_000L
    private const val MS = 1_000L

    /** To the moment the next one starts; no end is known yet: never. */
    fun msLeft(durationMs: Long, positionMs: Long): Long =
        if (durationMs > 0L) durationMs - GOES_MS - positionMs else Long.MAX_VALUE

    fun isDue(msLeft: Long): Boolean = msLeft in 0L..STANDS_MS

    fun seconds(msLeft: Long): Int = ((msLeft + MS - 1) / MS).toInt().coerceIn(0, (STANDS_MS / MS).toInt())
}
