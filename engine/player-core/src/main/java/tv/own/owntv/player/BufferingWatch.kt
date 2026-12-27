package tv.own.owntv.player

/**
 * A channel whose first pictures are on screen and whose buffer never fills: data arrives, so it is not a silent
 * server, and the player says it is loading, so it is not a frozen picture. It stood grey under the spinner until the
 * viewer changed the channel.
 */
internal class BufferingWatch {
    private var movedAt = 0L
    private var buffered = 0f
    private var shown = 0

    /**
     * Every look of the watchdog; [buffered] is libVLC's percent or the system player's milliseconds.
     * True once neither the buffer nor the picture has moved for [LIMIT_MS] of loading, and then not before as long
     * again: said at every look, it put off the very reconnect it had asked for.
     */
    fun isStuck(now: Long, loading: Boolean, buffered: Float, shown: Int): Boolean {
        val moved = !loading || movedAt == 0L || buffered != this.buffered || shown != this.shown
        if (moved) movedAt = now
        this.buffered = buffered
        this.shown = shown
        val stuck = now - movedAt >= LIMIT_MS
        if (stuck) movedAt = now
        return stuck
    }

    fun reset() {
        movedAt = 0L
    }

    companion object {
        /** As long as a server may stay silent: a slow connection fills the buffer slowly, and still fills it. */
        const val LIMIT_MS = 20_000L
    }
}
