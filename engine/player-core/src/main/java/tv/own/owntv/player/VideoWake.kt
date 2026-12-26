package tv.own.owntv.player

/** What to do about libVLC's video track after the picture was given a new surface (see LivePreviewEngine.wakeVideo). */
internal object VideoWake {
    enum class Step { DONE, WAIT, ENABLE }

    /** How often the track is looked at. */
    const val LOOK_MS = 60L

    /** An old video output that never says it has closed is not waited for longer than this. */
    const val PATIENCE_MS = 1_500L

    /** The track is on by itself, or there is none to switch on: nobody looks further than this. */
    const val GIVE_UP_MS = 6_000L

    /** A track still on this long after the change stays on: libVLC switches it off at once, if at all. */
    const val SETTLED_MS = 300L

    /** [track]: the video track playing, -1 for none. [tracks]: how many the stream has. [vouts]: outputs still open. */
    fun step(track: Int, tracks: Int, vouts: Int, waitedMs: Long): Step = when {
        waitedMs > GIVE_UP_MS -> Step.DONE
        track != NO_TRACK -> if (waitedMs > SETTLED_MS) Step.DONE else Step.WAIT
        tracks <= 0 -> Step.WAIT
        vouts <= 0 || waitedMs > PATIENCE_MS -> Step.ENABLE
        else -> Step.WAIT
    }

    private const val NO_TRACK = -1
}
