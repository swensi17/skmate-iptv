package tv.own.owntv.features.epg

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Reads what a moving list needs, the nearest first. Only what is wanted now is read: what the list has already left
 * is dropped, so a held key brings no queue behind it, and one slow answer does not keep the others waiting. All calls
 * come on one thread; [read] goes to another by itself. It says whether there was anything: an empty answer is asked
 * for [TIMES] in all, a little later each time.
 */
internal class AheadReader<K : Any>(
    private val scope: CoroutineScope,
    private val isKnown: (K) -> Boolean,
    private val read: suspend (K) -> Boolean,
    private val onRead: () -> Unit,
) {
    private var wanted: List<K> = emptyList()
    private var atOnce = 0
    private val running = HashMap<K, Job>()
    private val empty = HashMap<K, Int>()
    private val resting = HashSet<K>()

    /** [keys] in the order of need, [atOnce] of them read together. */
    fun want(keys: List<K>, atOnce: Int) {
        wanted = keys
        this.atOnce = atOnce
        val needed = keys.toHashSet()
        val left = running.filterKeys { it !in needed }
        left.forEach { (key, job) ->
            running.remove(key)
            job.cancel()
        }
        next()
    }

    /** Asked for at least once, and there was nothing. */
    fun isEmpty(key: K): Boolean = key in empty

    /** What was read before is no longer true: the empty ones are asked for anew. */
    fun forget() {
        running.values.toList().forEach { it.cancel() }
        running.clear()
        empty.clear()
        resting.clear()
    }

    private fun next() {
        for (key in wanted) {
            if (running.size >= atOnce) return
            if (isDue(key)) start(key)
        }
    }

    private fun isDue(key: K): Boolean =
        key !in running && key !in resting && (empty[key] ?: 0) < TIMES && !isKnown(key)

    private fun start(key: K) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val found = try {
                read(key)
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                false
            }
            // Left behind meanwhile: another reading of the same may already be on its way.
            ensureActive()
            running.remove(key)
            if (found) empty.remove(key) else rest(key)
            onRead()
            next()
        }
        running[key] = job
        job.start()
    }

    private fun rest(key: K) {
        empty[key] = (empty[key] ?: 0) + 1
        resting += key
        scope.launch {
            delay(AGAIN_MS)
            resting -= key
            next()
        }
    }

    private companion object {
        const val TIMES = 3
        const val AGAIN_MS = 3_000L
    }
}
