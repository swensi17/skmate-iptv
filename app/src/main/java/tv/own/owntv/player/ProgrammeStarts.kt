package tv.own.owntv.player

/**
 * Where |◀ goes from [watching]: a few seconds into a programme, back to its start; at its start, to the start of
 * the one before it, on the same day or not. The list may come in any order (the guide reads the archive newest
 * first). Null with nothing earlier.
 */
internal fun previousStart(programmes: List<LiveProgramme>, watching: Long): Long? {
    val on = programmes.filter { watching >= it.startMs && watching < it.stopMs }.maxOfOrNull { it.startMs }
    if (on != null && watching - on > PROGRAMME_START_GRACE_MS) return on
    val before = on ?: watching
    return programmes.filter { it.startMs < before }.maxOfOrNull { it.startMs }
}

/** Where ▶| goes from [watching]: the start of the nearest later programme. Null with none. */
internal fun nextStart(programmes: List<LiveProgramme>, watching: Long): Long? =
    programmes.filter { it.startMs > watching }.minOfOrNull { it.startMs }

/** Closer to a programme's start than this, |◀ goes to the one before. */
private const val PROGRAMME_START_GRACE_MS = 10_000L
