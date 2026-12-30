package tv.own.owntv.core.live

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps an automatic refresh of a playlist or a guide out of the viewer's way: it does not start while the app is
 * being opened, and between two portions of rows it stops while something is playing. On a weak TV the daily refresh
 * began with the first screen and went on under the channel opened meanwhile.
 *
 * Every wait has an end, so whoever watches all day still gets a fresh guide. What the user asks for never waits.
 */
class ViewerFirst(
    private val watch: WatchSession,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    @Volatile private var openedAt = clock()
    private val waitingSince = ConcurrentHashMap<String, Long>()
    private val asked = MutableStateFlow(0)

    /** The app came to the screen. */
    fun opened() {
        openedAt = clock()
    }

    /**
     * Waits for the refresh's turn. False: not yet, and this run has waited long enough; the caller comes back later,
     * because the system ends a background job after ten minutes. [hasData] is false for a source with nothing stored:
     * its first import does not wait for the app to settle.
     */
    suspend fun awaitTurn(job: String, hasData: Boolean): Boolean {
        val now = clock()
        val since = waitingSince.compute(job) { _, was -> was?.takeIf { now - it < FORGET_MS } ?: now } ?: now
        val left = since + LONGEST_WAIT_MS - now
        try {
            val quiet = left <= 0 || withTimeoutOrNull(minOf(left, RUN_WAIT_MS)) {
                awaitQuiet(hasData)
                true
            } == true
            if (!quiet && clock() - since < LONGEST_WAIT_MS) return false
            waitingSince.remove(job)
            return true
        } catch (c: CancellationException) {
            waitingSince.remove(job)
            throw c
        }
    }

    private suspend fun awaitQuiet(hasData: Boolean) {
        while (true) {
            val settling = if (hasData) openedAt + SETTLE_MS - clock() else 0
            when {
                settling > 0 -> delay(settling)
                watch.watching.value.isNotEmpty() -> watch.awaitIdle()
                else -> return
            }
        }
    }

    /** The user waits for [turn], held by a refresh that may be pausing: its pauses end until then. */
    suspend fun <T> asked(turn: suspend () -> T): T {
        asked.update { it + 1 }
        try {
            return turn()
        } finally {
            asked.update { it - 1 }
        }
    }

    /** For the coroutine of one automatic refresh: gives [yieldToViewer] its pauses. */
    fun pauses(): CoroutineContext = Pauses()

    internal inner class Pauses : AbstractCoroutineContextElement(PausesKey) {
        private val spent = AtomicLong()

        /** Short, so the server sees the download go on, and only [PAUSES_MS] of them in all. */
        suspend fun pause() {
            val left = PAUSES_MS - spent.get()
            if (left <= 0 || watch.watching.value.isEmpty() || asked.value > 0) return
            val from = clock()
            withTimeoutOrNull(minOf(left, PAUSE_MS)) {
                combine(watch.watching, asked) { watching, waiting -> watching.isEmpty() || waiting > 0 }.first { it }
            }
            spent.addAndGet(clock() - from)
        }
    }

    internal companion object {
        /** From the app's opening to the first automatic refresh. */
        const val SETTLE_MS = 150_000L

        /** One run's wait, well inside the ten minutes the system gives it. */
        const val RUN_WAIT_MS = 4 * 60_000L

        /** After this the refresh goes on under the picture, only slower. */
        const val LONGEST_WAIT_MS = 45 * 60_000L

        /** A wait nobody came back to is not counted. */
        const val FORGET_MS = 2 * LONGEST_WAIT_MS
        const val PAUSE_MS = 15_000L
        const val PAUSES_MS = 4 * 60_000L
    }
}

internal object PausesKey : CoroutineContext.Key<ViewerFirst.Pauses>

/** Between two portions of rows: an automatic refresh stops here while something is playing, anything else goes on. */
internal suspend fun yieldToViewer() {
    currentCoroutineContext()[PausesKey]?.pause()
}
