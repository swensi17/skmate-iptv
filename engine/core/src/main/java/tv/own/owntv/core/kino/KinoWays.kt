package tv.own.owntv.core.kino

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * The two servers with the same catalogue: some providers in Russia close the first one whole. The one that answered
 * the last time is asked first; when it fails, or is silent for [waitMs], the other one is asked too, and the first
 * whole answer is taken. [saved] and [save] keep the way over a restart.
 */
internal class KinoWays(
    private val get: suspend (String) -> String,
    saved: () -> Int = { MAIN },
    private val save: (Int) -> Unit = {},
    private val waitMs: Long = WAIT_MS,
    // A closed address holds its connection for long: nobody waits for the one that lost.
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private class Answer(val server: Int, val text: String?, val failure: IOException? = null)

    private val kept by lazy(saved)

    @Volatile
    private var chosen: Int? = null

    /** Which server answered the last time. */
    val last: Int get() = (chosen ?: kept).coerceIn(0, SERVERS.lastIndex)

    /** The page of that [name], whole. */
    suspend fun text(name: String): String {
        val first = last
        val one = asked(first, name)
        var two: Deferred<Answer>? = null
        try {
            val early = withTimeoutOrNull(waitMs) { one.await() }
            if (early?.text != null) return taken(early)
            val other = asked(1 - first, name).also { two = it }
            // The mark is a few bytes: a viewer without the network is told so soon.
            val answer = withTimeoutOrNull(if (name == VERSION) waitMs * 2 else Long.MAX_VALUE) {
                if (early == null) sooner(one, other) else other.await()
            } ?: throw IOException("$name: no answer in time")
            if (answer.text != null) return taken(answer)
            throw early?.failure ?: answer.failure ?: IOException("$name: no answer")
        } finally {
            one.cancel()
            two?.cancel()
        }
    }

    /** The first whole answer of the two; when neither is whole, the later one. */
    private suspend fun sooner(one: Deferred<Answer>, two: Deferred<Answer>): Answer {
        val answer = select {
            one.onAwait { it to two }
            two.onAwait { it to one }
        }
        return if (answer.first.text != null) answer.first else answer.second.await()
    }

    @Suppress("TooGenericExceptionCaught")
    private fun asked(server: Int, name: String): Deferred<Answer> = scope.async {
        try {
            val text = get(SERVERS[server] + name)
            if (isWhole(name, text)) Answer(server, text) else Answer(server, null, IOException("$name: not whole"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Answer(server, null, e)
        } catch (e: RuntimeException) {
            Answer(server, null, IOException("$name: ${e.message}", e))
        }
    }

    private fun taken(answer: Answer): String {
        if (answer.server != last) {
            chosen = answer.server
            save(answer.server)
        }
        return answer.text.orEmpty()
    }

    companion object {
        const val MAIN = 0
        private const val VERSION = "version"
        private const val WAIT_MS = 4_000L
        internal val SERVERS = listOf("https://nutrokstore.xyz/skmate/tv/kino/", "https://skmate.uz/zal/kino/")
        private val Films = Regex(""""films"\s*:\s*\[\s*[\[{]""")

        /** A provider answers with a page of its own, and a line may break halfway: neither is the catalogue. */
        internal fun isWhole(name: String, text: String): Boolean {
            val body = text.trim()
            if (!body.startsWith("{") || !body.endsWith("}")) return false
            return when {
                name.startsWith("v1.json") || name.startsWith("known.json") -> Films.containsMatchIn(body)
                name == VERSION || name.startsWith("tube-") -> "\"v\"" in body
                else -> true
            }
        }
    }
}
