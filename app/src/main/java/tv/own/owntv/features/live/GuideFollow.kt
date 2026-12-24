package tv.own.owntv.features.live

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.live.EpgNowNext

/** The soonest the guide is read again, so a programme that ends in the past cannot spin the loop. */
private const val GUIDE_RECHECK_MIN_MS = 30_000L

/** How often a channel without a programme is read again while a guide is arriving. */
private const val GUIDE_ARRIVAL_MS = 8_000L

/** How long a guide lookup waits for the channels' matches to be read from storage. */
internal const val CUSTOM_WAIT_MS = 3_000L

/** The first value that is there, or null when none came within [ms]. */
internal suspend fun <T : Any> Flow<T?>.loadedWithin(ms: Long): T? = withTimeoutOrNull(ms) { filterNotNull().first() }

/**
 * When to read a channel with no programme again: every few seconds while a guide is [coming], once more when it is
 * in (its last batch may land just after), and otherwise not before the next guide download begins. One per channel.
 */
internal class GuideArrival(private val coming: Flow<Boolean>, private val everyMs: Long = GUIDE_ARRIVAL_MS) {
    private var due = false

    suspend fun next() {
        if (coming.first()) {
            due = true
        } else if (due) {
            due = false
        } else {
            coming.first { it }
            due = true
        }
        delay(everyMs)
    }
}

/**
 * A channel's programme for as long as it is watched: read now, and again when the one on air ends (or the
 * next one begins); with no programme it waits for [arrival], or ends without one. Read once, the info kept the
 * finished programme until the channel was changed.
 */
internal suspend fun FlowCollector<Pair<Long?, EpgNowNext?>>.followGuide(
    id: Long?,
    now: () -> Long = System::currentTimeMillis,
    minWaitMs: Long = GUIDE_RECHECK_MIN_MS,
    arrival: GuideArrival? = null,
    read: suspend () -> EpgNowNext?,
) {
    while (true) {
        val guide = read()
        emit(id to guide)
        val turn = guide?.now?.stopMs ?: guide?.next?.startMs
        if (turn != null) delay((turn - now()).coerceAtLeast(minWaitMs)) else (arrival ?: return).next()
    }
}
