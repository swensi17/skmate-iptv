package tv.own.owntv.player

/**
 * Tells that an archive went on from its beginning after a pause. A provider closes the connection of a paused
 * recording, libVLC asks for the rest by itself, and a server that cannot send from the middle sends it all again:
 * the clock falls back to the first second. Only the time after a pause is watched, and one fall is told once.
 */
internal class PausedArchiveClock(private val now: () -> Long) {
    private var paused = false
    private var until = 0L

    fun reset() {
        paused = false
        until = 0L
    }

    fun onPause() {
        paused = true
    }

    /** What had been read ahead plays out first, so the fall may come well after Play. */
    fun onPlay() {
        if (paused) until = now() + WATCHED_MS
        paused = false
    }

    /** The stream's clock moved [from] one place [to] another. */
    fun startedOver(from: Long, to: Long): Boolean {
        val fell = now() < until && from - to > FALL_MS
        if (fell) until = 0L
        return fell
    }

    companion object {
        const val WATCHED_MS = 180_000L
        const val FALL_MS = 5_000L
    }
}
