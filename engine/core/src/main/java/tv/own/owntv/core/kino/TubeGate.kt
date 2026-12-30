package tv.own.owntv.core.kino

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Whether YouTube opens for this viewer. Neither the country nor the address is asked: [probe] reads a small picture of
 * the site. It is closed when that failed twice while the catalogue's own server answered ([reaches]); without the
 * network nothing is decided. [saved] and [save] keep the word, so that the rows do not jump at the next start.
 */
class TubeGate(
    private val probe: suspend () -> Boolean,
    private val reaches: suspend () -> Boolean,
    saved: () -> Boolean = { false },
    private val save: (Boolean) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
    private val waitMs: Long = WAIT_MS,
    private val againMs: Long = AGAIN_MS,
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private val closed by lazy { MutableStateFlow(saved()) }
    private var askedAt: Long? = null
    private var askedOn: String? = null

    /** The last question was left without a word: a network just switched on carries nothing yet. */
    private var isOwed = false

    val isClosed: StateFlow<Boolean> by lazy { closed.asStateFlow() }

    /** Asks the site, unless it was asked in the last minutes over the same [network]; [isForced]: anyway. */
    suspend fun look(network: String? = askedOn, isForced: Boolean = false) = lock.withLock {
        val isFresh = askedAt?.let { now() - it in 0 until FRESH_MS } == true && network == askedOn
        if (isFresh && !isForced) return@withLock
        val opens = answers() || answers()
        isOwed = !opens && !isReached()
        if (isOwed) return@withLock
        askedAt = now()
        askedOn = network
        set(!opens)
    }

    /** For as long as the app is on screen: every other network of [networks] is asked over. */
    suspend fun watch(networks: Flow<String?>) = networks.collectLatest { if (it != null) look(it) }

    /** For as long as the hall is: a closed site is asked again, as a VPN of the router changes nothing on the device. */
    suspend fun recheck() {
        while (true) {
            delay(againMs)
            if (closed.value || isOwed) look(isForced = true)
        }
    }

    /** Its player did not come in time; without the network no other site does either. */
    fun silent() {
        scope.launch { if (isReached()) set(true) }
    }

    /** A clip of it plays. */
    fun played() = set(false)

    private fun set(isClosed: Boolean) {
        if (closed.value == isClosed) return
        closed.value = isClosed
        save(isClosed)
    }

    /** A closed address holds its connection for long: nobody waits for it past the time. */
    private suspend fun answers(): Boolean {
        val asked = scope.async { heard(probe) }
        return try {
            withTimeoutOrNull(waitMs) { asked.await() } == true
        } finally {
            asked.cancel()
        }
    }

    private suspend fun isReached(): Boolean = heard(reaches)

    /** It is asked at every start, so nothing that goes wrong in a device's own network code may close the app. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun heard(ask: suspend () -> Boolean): Boolean = try {
        ask()
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    }

    private companion object {
        const val WAIT_MS = 4_000L
        const val FRESH_MS = 600_000L
        const val AGAIN_MS = 60_000L
    }
}
