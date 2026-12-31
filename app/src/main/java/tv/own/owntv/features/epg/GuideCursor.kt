package tv.own.owntv.features.epg

import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** The programme on at [time] in a row, or null in a stretch with nothing on. */
internal fun programmeAt(progs: List<EpgProgrammeEntity>?, time: Long): EpgProgrammeEntity? =
    progs?.firstOrNull { time in it.startMs until it.stopMs }

/** Where ◀ ([dir] -1) or ▶ (+1) takes the cursor: programme by programme, half an hour at a time across gaps. */
internal fun cursorStep(
    progs: List<EpgProgrammeEntity>,
    cursor: Long,
    dir: Int,
    windowStart: Long,
    windowEnd: Long,
): Long {
    val target = if (dir > 0) stepOn(progs, cursor) else stepBack(progs, cursor)
    return target.coerceIn(windowStart, windowEnd - 1)
}

private fun stepOn(progs: List<EpgProgrammeEntity>, cursor: Long): Long {
    val from = programmeAt(progs, cursor)?.stopMs
    val next = progs.firstOrNull { it.startMs >= (from ?: cursor) && it.startMs > cursor }?.startMs
    val isNear = next != null && next - (from ?: cursor) <= GAP_STEP_MS
    return if (isNear) next else from ?: (cursor + GAP_STEP_MS)
}

private fun stepBack(progs: List<EpgProgrammeEntity>, cursor: Long): Long {
    val until = programmeAt(progs, cursor)?.startMs ?: cursor
    val previous = progs.lastOrNull { it.stopMs <= until }
    val isNear = previous != null && until - previous.stopMs <= GAP_STEP_MS
    return if (isNear) previous.startMs else until - GAP_STEP_MS
}

/** Across a gap the cursor moves by half an hour, rather than leaping hours to the next programme. */
private const val GAP_STEP_MS = 30L * 60 * 1000
