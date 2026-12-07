package tv.own.owntv.features.live

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import tv.own.owntv.core.live.EpgNowNext

/** The soonest the guide is read again, so a programme that ends in the past cannot spin the loop. */
private const val GUIDE_RECHECK_MIN_MS = 30_000L

/**
 * A channel's programme for as long as it is watched: read now, and again when the one on air ends (or the
 * next one begins). Read once, the info kept the finished programme until the channel was changed.
 */
internal suspend fun FlowCollector<Pair<Long?, EpgNowNext?>>.followGuide(
    id: Long?,
    now: () -> Long = System::currentTimeMillis,
    minWaitMs: Long = GUIDE_RECHECK_MIN_MS,
    read: suspend () -> EpgNowNext?,
) {
    while (true) {
        val guide = read()
        emit(id to guide)
        val turn = guide?.now?.stopMs ?: guide?.next?.startMs ?: return
        delay((turn - now()).coerceAtLeast(minWaitMs))
    }
}
