package tv.own.owntv.player

/** Presses closer than this are one hold (a TV repeats a held key every 30-100 ms). */
internal const val HOLD_GAP_MS = 250L

/**
 * Held ◀ ▶, as a video site's scrubber: slow at first, then faster the longer the key stays down. Seconds of the
 * programme moved per second held; it counts time, not the key's repeats, so every TV moves at the same pace.
 */
internal fun holdSpeed(heldMs: Long): Int = when {
    heldMs < HOLD_STAGE_1_MS -> HOLD_SPEED_1
    heldMs < HOLD_STAGE_2_MS -> HOLD_SPEED_2
    heldMs < HOLD_STAGE_3_MS -> HOLD_SPEED_3
    heldMs < HOLD_STAGE_4_MS -> HOLD_SPEED_4
    else -> HOLD_SPEED_5
}

/** The seconds one repeat of a held key moves: the speed for how long it is held, over the time since the last one. */
internal fun holdStepSec(heldMs: Long, sinceLastMs: Long): Double =
    holdSpeed(heldMs) * sinceLastMs.coerceIn(0L, HOLD_GAP_MS) / MS_IN_SEC

/**
 * Forward, a step slows down as live comes near: at half an hour a second today's last programmes flew by and the
 * archive ended on live. [baseSec] is the least it moves; [spanSec] is the time the step stands for: a held key's
 * repeat, or 1 for a press.
 */
internal fun approachStep(stepSec: Double, fromSec: Int, baseSec: Int, spanSec: Double = 1.0): Double =
    minOf(stepSec, maxOf(baseSec * spanSec, fromSec * APPROACH * spanSec))

/** One repeat of a held key, [fromSec] behind live: [holdStepSec], slowing down on the way forward. */
internal fun heldStepSec(heldMs: Long, sinceLastMs: Long, fromSec: Int, back: Boolean): Double {
    val step = holdStepSec(heldMs, sinceLastMs)
    return if (back) step else approachStep(step, fromSec, HOLD_SPEED_1, sinceLastMs / MS_IN_SEC)
}

/** One press of [stepSec], [fromSec] behind live: slowing down on the way forward, never below [tapSec]. */
internal fun pressStepSec(stepSec: Int, fromSec: Int, tapSec: Int, back: Boolean): Int =
    if (back) stepSec else approachStep(stepSec.toDouble(), fromSec, tapSec).toInt()

/** How much of the archive the timeline shows while seeking: a few programmes either side, not a whole week. */
internal const val SEEK_WINDOW_MS = 3 * 3_600_000L

/** A span of wall-clock time, in ms. */
internal data class SeekSpan(val from: Long, val to: Long)

/**
 * The span the seeking timeline shows: it ends at live, and once the dot goes deeper than its first tenth the span
 * turns a page back, so the dot lands near the right end again and keeps moving along a still bar. A span that slid
 * with the dot held the dot in place and moved the scale under it, which read as a seek that did nothing.
 * Never earlier than the archive reaches.
 */
internal fun seekWindow(watching: Long, now: Long, reachMs: Long, span: Long = SEEK_WINDOW_MS): SeekSpan {
    val w = if (reachMs > 0) minOf(span, reachMs) else span
    val lead = w / SPAN_LEAD_PARTS
    val page = (w - 2 * lead).coerceAtLeast(1)
    var from = now - w
    val short = from + lead - watching
    if (short > 0) from -= ((short + page - 1) / page) * page
    if (reachMs > 0) from = maxOf(from, now - reachMs)
    return SeekSpan(from, from + w)
}

/**
 * Whether the rewind that began at [from] has left the programme it began in: only then does the bar show the
 * programmes beside it. Until then, and once the presses are over, it is the one programme, as in the info.
 */
internal fun leftProgramme(list: List<LiveProgramme>, from: Long, watching: Long): Boolean {
    val home = list.firstOrNull { from >= it.startMs && from < it.stopMs } ?: return true
    return watching < home.startMs || watching >= home.stopMs
}

/** Where on the span a moment lies, 0..1. */
internal fun fracIn(t: Long, span: SeekSpan): Float =
    ((t - span.from).toFloat() / (span.to - span.from).coerceAtLeast(1)).coerceIn(0f, 1f)

/** The starts of the programmes inside the span (not at its ends), as shares of it: the marks on the timeline. */
internal fun programmeMarks(list: List<LiveProgramme>, span: SeekSpan): List<Float> =
    list.filter { it.startMs > span.from && it.startMs < span.to }.map { fracIn(it.startMs, span) }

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
private const val MS_IN_SEC = 1000.0

/** Share of what is left to live that one press forward, or one second of a held key, may cover. */
private const val APPROACH = 0.5
private const val SPAN_LEAD_PARTS = 10
private const val HOLD_STAGE_1_MS = 1_000L
private const val HOLD_STAGE_2_MS = 2_500L
private const val HOLD_STAGE_3_MS = 4_500L
private const val HOLD_STAGE_4_MS = 7_000L
private const val HOLD_SPEED_1 = 30
private const val HOLD_SPEED_2 = 90
private const val HOLD_SPEED_3 = 300
private const val HOLD_SPEED_4 = 900
private const val HOLD_SPEED_5 = 1_800
