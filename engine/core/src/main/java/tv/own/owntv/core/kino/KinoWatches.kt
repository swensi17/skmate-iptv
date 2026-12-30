package tv.own.owntv.core.kino

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.entity.MovieEntity
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** The key in the catalogue of what the app's own player shows; null for a film of a playlist. */
val MovieEntity.hallKey: String? get() = if (sourceId == KINO_SOURCE_ID) remoteId.orEmpty().substringBeforeLast(':').ifEmpty { null } else null

/** Where a film is now, in milliseconds. */
class WatchMoment(val at: Long, val length: Long, val isPlaying: Boolean)

/**
 * What the ten most watched are counted by: a film of the hall that has really played for five minutes is told to the
 * server by [send], its key alone, once a day from one device. It is told once and forgotten: whether that came through
 * matters to nobody here. [saved] and [save] keep the day and what was told on it.
 */
class KinoWatches(
    private val send: suspend (String) -> Unit,
    private val saved: () -> String = { "" },
    private val save: (String) -> Unit = {},
    private val today: () -> String,
    private val now: () -> Long,
    private val stepMs: Long = STEP_MS,
    private val scope: CoroutineScope,
) {
    private val played = ConcurrentHashMap<String, Long>()
    private var told: List<String>? = null

    /** Follows the film [key] till it is told; [moment] is asked every few seconds. */
    suspend fun follow(key: String, moment: () -> WatchMoment) = withContext(Dispatchers.Default) {
        if (!Key.matches(key)) return@withContext
        var last = moment()
        var at = now()
        while (!isTold(key)) {
            delay(stepMs)
            val next = moment()
            val time = now()
            add(key, playedBetween(last, next, time - at), next.length)
            last = next
            at = time
        }
    }

    internal fun add(key: String, ms: Long, length: Long) {
        val sum = (played[key] ?: 0L) + ms
        played[key] = sum
        if (sum >= enough(length)) tell(key)
    }

    @Synchronized
    internal fun isTold(key: String): Boolean = key in toldToday()

    @Suppress("TooGenericExceptionCaught")
    @Synchronized
    private fun tell(key: String) {
        val had = toldToday()
        if (key in had) return
        played.remove(key)
        val all = had + key
        told = all
        save(all.joinToString(" "))
        scope.launch {
            try {
                withTimeoutOrNull(WAIT_MS) { send(key) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                // Not told: one of many.
            } catch (_: RuntimeException) {
                // The same: nothing here may close the film.
            }
        }
    }

    /** The day, then the keys; those of another day are gone. */
    private fun toldToday(): List<String> {
        val day = today()
        val had = told ?: saved().split(' ')
        return (if (had.first() == day) had else listOf(day)).also { told = it }
    }

    internal companion object {
        private const val STEP_MS = 5_000L
        private const val WAIT_MS = 5_000L
        private const val ENOUGH_MS = 300_000L
        private const val SHORT_MS = 600_000L
        private val Key = Regex("[A-Za-z0-9_-]+")

        /** Of a short film its half. */
        fun enough(length: Long): Long = if (length in 1 until SHORT_MS) length / 2 else ENOUGH_MS

        /** A pause and a wait for the network do not move the film; a jump moves it further than the time allows. */
        fun playedBetween(from: WatchMoment, to: WatchMoment, passed: Long): Long =
            if (to.isPlaying) (to.at - from.at).coerceIn(0L, passed.coerceAtLeast(0L)) else 0L
    }
}
