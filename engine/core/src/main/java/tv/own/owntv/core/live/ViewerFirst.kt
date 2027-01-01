package tv.own.owntv.core.live

import android.content.Context
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps an automatic refresh of a playlist or a guide out of the viewer's way: it does not start while the app is
 * being opened, and between two portions of work it stops while something is playing or the remote is in use. On a weak TV the daily refresh
 * began with the first screen and went on under the channel opened meanwhile.
 *
 * Every wait has an end, so whoever watches all day still gets a fresh guide. What the user asks for never waits.
 */
class ViewerFirst(
    private val watch: WatchSession,
    private val notes: WaitNotes,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    @Volatile private var openedAt = clock()
    @Volatile private var touchedAt = Long.MIN_VALUE / 2
    private val asked = MutableStateFlow(0)
    private val gone = MutableStateFlow(false)

    /** When what the downloads have taken so far is worked off; the playlist and the guide come at the same time. */
    private val lineFreeAt = AtomicLong()

    /** The app came to the screen. */
    fun opened() {
        openedAt = clock()
    }

    /**
     * The app left the screen and nothing of it plays on. The player under it stays open for the way back, so
     * [watch] still names its playlist, although nobody is watching.
     */
    fun left() {
        gone.value = true
    }

    /** The app is on the screen again. */
    fun returned() {
        gone.value = false
    }

    /** A key of the remote or a finger on the screen: until it has been quiet for a while, the screen comes first. */
    fun touched() {
        touchedAt = clock()
        gone.value = false
    }

    private fun isWatched(): Boolean = !gone.value && watch.watching.value.isNotEmpty()

    private fun isBusy(): Boolean = isWatched() || clock() - touchedAt < CALM_MS

    /** Nothing plays, and the remote has been left alone for [CALM_MS]. */
    private suspend fun awaitCalm() {
        while (isBusy()) {
            combine(watch.watching, gone) { _, _ -> isWatched() }.first { !it }
            delay((touchedAt + CALM_MS - clock()).coerceAtLeast(0))
        }
    }

    /**
     * Waits for the refresh's turn. Null: not yet, and this run has waited long enough; the caller comes back later,
     * because the system ends a background job after ten minutes. [lastSyncAt] is null for a source with nothing
     * stored: its first import does not wait for the app to settle. [attempt] is the job's run count, from 0.
     */
    suspend fun awaitTurn(job: String, lastSyncAt: Long?, attempt: Int): Turn? {
        val asOf = wallClock()
        // On disk, so an evening of short visits adds up; a wait the source was refreshed after is over.
        val kept = notes.of(job)?.takeIf { it.since <= asOf && it.since > (lastSyncAt ?: Long.MIN_VALUE) }
        val wait = Wait(since = kept?.since ?: asOf, putOffs = if (attempt == 0) 0 else notes.of(job)?.putOffs ?: 0)
        notes.put(job, wait)
        val from = clock()
        val came = withTimeoutOrNull(RUN_WAIT_MS) {
            awaitQuiet(settle = lastSyncAt != null, until = wait.since + LONGEST_WAIT_MS)
            true
        }
        if (came == null) {
            notes.put(job, wait.copy(putOffs = wait.putOffs + 1))
            return null
        }
        val failures = (attempt - wait.putOffs).coerceAtLeast(0)
        // The wait and the pauses share one run. One that already broke off goes through without pauses.
        val budget = if (failures > 0) 0L else PAUSES_MS - (clock() - from)
        return Turn(failures, if (failures > 0) EmptyCoroutineContext else pauses(budget))
    }

    private suspend fun awaitQuiet(settle: Boolean, until: Long) {
        while (true) {
            val settling = if (settle) openedAt + SETTLE_MS - clock() else 0
            val left = until - wallClock()
            when {
                settling > 0 -> delay(settling)
                left <= 0 || !isBusy() -> return
                else -> withTimeoutOrNull(left) { awaitCalm() }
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
    internal fun pauses(budgetMs: Long): CoroutineContext = Pauses(budgetMs)

    internal inner class Pauses(private val budgetMs: Long) : AbstractCoroutineContextElement(PausesKey) {
        private val spent = AtomicLong()

        /** Short, so the server sees the download go on, and only [budgetMs] of them in all. */
        suspend fun pause() {
            val left = budgetMs - spent.get()
            if (left <= 0 || !isBusy() || asked.value > 0) return
            val from = clock()
            withTimeoutOrNull(minOf(left, PAUSE_MS)) {
                // Whichever comes first: a calm screen, or somebody who waits for this refresh to be over.
                merge(flow { emit(awaitCalm()) }, asked.filter { it > 0 }.map { }).first()
            }
            spent.addAndGet(clock() - from)
        }

        /**
         * [bytes] of a download have come. At full speed it takes half of a narrow line, and the channel on it stops
         * every half a minute till the file is in: under a picture all of them together take [PACE_BYTES] a second.
         */
        suspend fun pace(bytes: Int) {
            if (!isWatched() || asked.value > 0) return
            val now = clock()
            val until = lineFreeAt.updateAndGet { maxOf(it, now) + bytes * MS_IN_SEC / PACE_BYTES }
            delay(until - now)
        }
    }

    internal companion object {
        /** From the app's opening to the first automatic refresh. */
        const val SETTLE_MS = 150_000L

        /** One run's wait, well inside the ten minutes the system gives it. */
        const val RUN_WAIT_MS = 4 * 60_000L

        /** After this the refresh goes on under the picture, only slower. */
        const val LONGEST_WAIT_MS = 45 * 60_000L

        const val PAUSE_MS = 15_000L

        /** After the last key: somebody walking through a list stops to read for a second or two. */
        const val CALM_MS = 4_000L

        /** For the waiting and the pauses of one run together. */
        const val PAUSES_MS = 4 * 60_000L

        /** A download beside a playing channel, bytes a second: about 1.3 Mbit/s. */
        const val PACE_BYTES = 160 * 1024L
        private const val MS_IN_SEC = 1_000L
    }
}

/**
 * A refresh may begin: [failures] of its earlier runs broke off, those that only waited are not among them, and
 * [pauses] is the context to write in.
 */
class Turn(val failures: Int, val pauses: CoroutineContext = EmptyCoroutineContext)

/** Since when a job waits (wall clock), and how many of its runs ended in waiting. */
data class Wait(val since: Long, val putOffs: Int)

interface WaitNotes {
    fun of(job: String): Wait?

    fun put(job: String, wait: Wait)
}

/** On disk: the TV is switched off sooner than a long wait ends. */
internal class StoredWaits(context: Context) : WaitNotes {
    private val notes = context.getSharedPreferences("refresh_waits", Context.MODE_PRIVATE)

    override fun of(job: String): Wait? {
        val since = notes.getLong(job, -1L).takeIf { it >= 0 } ?: return null
        return Wait(since, notes.getInt(putOffs(job), 0))
    }

    override fun put(job: String, wait: Wait) =
        notes.edit().putLong(job, wait.since).putInt(putOffs(job), wait.putOffs).apply()

    private fun putOffs(job: String) = "$job-put-offs"
}

internal object PausesKey : CoroutineContext.Key<ViewerFirst.Pauses>

/** Whether this is an automatic refresh, which gives way to the viewer. */
internal suspend fun isGivingWay(): Boolean = currentCoroutineContext()[PausesKey] != null

/**
 * Where a refresh works. One nobody waits for has a single thread below everything on the screen; the playlist's and
 * the guide's go through it in turn, so on two cores one is always the viewer's. Anything else keeps to [usual].
 */
internal suspend fun workDispatcher(usual: CoroutineDispatcher): CoroutineDispatcher =
    if (isGivingWay()) quietThread else usual

private val quietThread: CoroutineDispatcher by lazy {
    Executors.newSingleThreadExecutor { work ->
        Thread(
            {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                work.run()
            },
            "quiet-refresh",
        )
    }.asCoroutineDispatcher()
}

/** Between two portions: an automatic refresh stops here while something plays or keys are pressed, others go on. */
internal suspend fun yieldToViewer() {
    currentCoroutineContext()[PausesKey]?.pause()
}

/** After every [bytes] downloaded: an automatic refresh leaves the line to the channel that is playing. */
internal suspend fun paceUnderViewer(bytes: Int) {
    currentCoroutineContext()[PausesKey]?.pace(bytes)
}
