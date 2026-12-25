package tv.own.owntv.player

/**
 * A channel whose first pictures are on screen and whose buffer never fills: data arrives, so it is not a silent
 * server, and the player says it is loading, so it is not a frozen picture. It stood grey under the spinner until the
 * viewer changed the channel.
 */
internal class BufferingWatch {
    private var movedAt = 0L
    private var percent = 0f
    private var shown = 0

    /** Every look of the watchdog. True once neither the buffer nor the picture has moved for [LIMIT_MS] of loading. */
    fun isStuck(now: Long, loading: Boolean, percent: Float, shown: Int): Boolean {
        val moved = !loading || movedAt == 0L || percent != this.percent || shown != this.shown
        if (moved) movedAt = now
        this.percent = percent
        this.shown = shown
        return now - movedAt >= LIMIT_MS
    }

    fun reset() {
        movedAt = 0L
    }

    companion object {
        /** As long as a server may stay silent: a slow connection fills the buffer slowly, and still fills it. */
        const val LIMIT_MS = 20_000L
    }
}
