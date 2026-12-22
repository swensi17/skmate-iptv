package tv.own.owntv.core.live

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Brings back a live channel that was playing and was then given up on: the engines stop trying after a couple of
 * minutes, so a longer outage left the error on screen until somebody pressed Retry.
 *
 * Tried when the network returns, and once a minute besides, since an outage beyond the router never shows as a
 * lost network. A channel that never played is left alone: there the error is the answer.
 */
class LiveRevival(
    private val everyMs: Long = EVERY_MS,
    private val maxTries: Int = MAX_TRIES,
    private val retry: () -> Unit,
) {
    /** What the player shows: which channel, and whether it plays or has given up. */
    data class Picture(val channelId: Long?, val playing: Boolean, val failed: Boolean)

    private var playedId: Long? = null
    private var tries = 0

    suspend fun watch(pictures: Flow<Picture>, online: Flow<Boolean>) {
        pictures.distinctUntilChanged().collectLatest { now ->
            if (now.playing && !now.failed) {
                // While a new channel opens, the picture of the one before still counts as playing for a moment.
                delay(PLAYED_AFTER_MS)
                playedId = now.channelId
                tries = 0
            }
            if (!now.failed || now.channelId == null || now.channelId != playedId) return@collectLatest
            while (tries < maxTries) {
                withTimeoutOrNull(everyMs) {
                    online.first { !it }
                    online.first { it }
                }
                // Still no network: nothing to open, and no try spent on it.
                online.first { it }
                tries++
                retry()
            }
        }
    }

    companion object {
        const val EVERY_MS = 60_000L
        const val PLAYED_AFTER_MS = 3_000L

        /** An hour or so of trying; past that the channel is gone rather than interrupted. */
        const val MAX_TRIES = 60
    }
}
