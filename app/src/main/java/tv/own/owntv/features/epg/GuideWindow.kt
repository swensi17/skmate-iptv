package tv.own.owntv.features.epg

/** The time the guide covers: from the oldest programme that can still be replayed to the last day kept. */
internal data class GuideWindow(val start: Long, val end: Long) {
    companion object {
        private const val HALF_HOUR_MS = 30L * 60 * 1000
        private const val DAY_MS = 48 * HALF_HOUR_MS

        /** Two past hours at the least, so the "now" marker has programmes on its left. */
        private const val VISIBLE_PAST_MS = 4 * HALF_HOUR_MS

        /** Within what the guide's storage keeps of the past. */
        private const val LONGEST_PAST_MS = 7 * DAY_MS

        /**
         * [catchupDays] is the longest archive among the channels. [daysAhead] is also how many days are stored: the
         * guide scrolls as far as it has programmes.
         */
        fun at(now: Long, catchupDays: Int, daysAhead: Int): GuideWindow {
            val aligned = now - now % HALF_HOUR_MS
            val past = (catchupDays * DAY_MS).coerceIn(VISIBLE_PAST_MS, LONGEST_PAST_MS)
            return GuideWindow(start = aligned - past, end = aligned + daysAhead * DAY_MS)
        }
    }
}
