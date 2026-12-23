package tv.own.owntv.core.epg

import tv.own.owntv.core.network.HttpClient
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * How long a guide server that answered "too many requests" is left alone. The moment is stored with the
 * source ([EpgSource.retryAt]), so closing and opening the app does not start the requests again.
 */
object EpgBackoff {

    /** The wait a refusal asks for: the server's own Retry-After, else 15 min doubling to 12 h. */
    fun retryAt(now: Long, retryAfterMs: Long?, failures: Int): Long {
        val wait = retryAfterMs?.coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)
            ?: (FIRST_WAIT_MS shl failures.coerceIn(0, MAX_DOUBLINGS)).coerceAtMost(MAX_GUESS_MS)
        return now + wait
    }

    /** True while [retryAt] is ahead. One further ahead than any wait means the clock was moved: ignored. */
    fun isHeld(retryAt: Long?, now: Long): Boolean = retryAt != null && retryAt > now && retryAt - now <= MAX_WAIT_MS

    /** 429, or 503 with a Retry-After: the server is there and asks for a pause. */
    fun isPause(error: Throwable): Boolean = error is HttpClient.HttpStatusException &&
        (error.code == TOO_MANY_REQUESTS || (error.code == UNAVAILABLE && error.retryAfterMs != null))

    /** Retry-After as milliseconds from [now]: whole seconds or an HTTP date. Null when absent or unreadable. */
    fun parseRetryAfter(header: String?, now: Long): Long? {
        val raw = header?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { return if (it < 0) null else it.coerceAtMost(MAX_WAIT_MS / MS_PER_SECOND) * MS_PER_SECOND }
        val format = SimpleDateFormat(HTTP_DATE, Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
        return format.parse(raw, ParsePosition(0))?.let { (it.time - now).coerceAtLeast(0L) }
    }

    private const val TOO_MANY_REQUESTS = 429
    private const val UNAVAILABLE = 503
    private const val MS_PER_SECOND = 1_000L
    private const val MIN_WAIT_MS = 60_000L
    private const val FIRST_WAIT_MS = 15 * 60_000L
    private const val MAX_DOUBLINGS = 6
    private const val MAX_GUESS_MS = 12 * 3_600_000L
    private const val MAX_WAIT_MS = 24 * 3_600_000L
    private const val HTTP_DATE = "EEE, dd MMM yyyy HH:mm:ss zzz"
}
