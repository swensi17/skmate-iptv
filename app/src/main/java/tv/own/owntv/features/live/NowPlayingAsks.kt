package tv.own.owntv.features.live

/**
 * The channels whose current programme is being read right now. Several lists ask at once (the channels screen, the
 * recent ones under the player, search): each reads only what nobody is reading yet, and none stops another's read.
 */
internal class NowPlayingAsks {
    private val reading = HashSet<Long>()

    /** Those of [ids] nobody is reading yet, now counted as being read. */
    fun claim(ids: List<Long>): Set<Long> = ids.filterTo(LinkedHashSet()) { reading.add(it) }

    /** The read of [ids] ended, answered or not: they may be asked for again. */
    fun done(ids: Set<Long>) {
        reading.removeAll(ids)
    }

    fun clear() = reading.clear()
}
