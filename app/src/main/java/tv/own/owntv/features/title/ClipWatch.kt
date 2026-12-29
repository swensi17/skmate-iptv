package tv.own.owntv.features.title

/**
 * When a trailer behind a page may be seen. YouTube writes the clip's name over its first seconds, keeps a pause sign
 * in the middle after every stop, starts with a small picture, and lays cards with other clips over the end: none of
 * that is ever shown, the still stands there instead.
 */
internal class ClipWatch {
    /** The clip is what the page shows now. */
    var shown = false
        private set

    /** It is done with: the cards come next. */
    var over = false
        private set

    /** It has begun to play at least once. */
    var heard = false
        private set
    private var seen = false
    private var sharp = false
    private var playing = false
    private var from = 0f
    private var at = 0f
    private var ends = Float.POSITIVE_INFINITY

    /** Nothing worth showing came of it in the time given. */
    fun isUseless(sinceAskedMs: Long, sinceHeardMs: Long): Boolean =
        if (heard) !seen && !sharp && sinceHeardMs >= SHARP_MS else sinceAskedMs >= GIVE_UP_MS

    fun playing(on: Boolean) {
        if (on && !playing) from = at
        if (on) heard = true else shown = false
        playing = on
        look()
    }

    fun second(second: Float) {
        at = second
        look()
    }

    fun duration(seconds: Float) {
        if (seconds > 0f) ends = leaveAt(seconds)
        look()
    }

    fun quality(good: Boolean) {
        sharp = good
        look()
    }

    fun ended() {
        over = true
        shown = false
    }

    private fun look() {
        if (over || !playing) return
        if (at >= ends) return ended()
        val clear = at >= LEAD_S && at - from >= if (seen) AGAIN_S else LEAD_S
        if (clear && (sharp || seen)) {
            seen = true
            shown = true
        }
    }

    companion object {
        /** The clip's name lies over its first seconds. */
        private const val LEAD_S = 3.2f

        /** After a stop the pause sign stays for some three seconds. */
        private const val AGAIN_S = 4f
        private const val SHARP_MS = 14_000L
        private const val GIVE_UP_MS = 12_000L
        private const val CARDS_S = 21f
        private const val MOST_SEEN = 0.7f

        /** Where a clip of [duration] seconds is left: before the cards, but not before most of it was seen. */
        fun leaveAt(duration: Float): Float = maxOf(duration * MOST_SEEN, duration - CARDS_S)
    }
}
