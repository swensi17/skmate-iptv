package tv.own.owntv.player

import android.content.Context
import java.security.MessageDigest

/**
 * How much of the live buffer a channel may start on, learned for each server.
 *
 * libVLC and the system player hold the first picture until the buffer is in, so its length is most of the time a
 * switch takes. One length for every provider is either too long for a good one or too short for a poor one. Here a
 * server earns a shorter start by playing without a stall: [FIRST_STEP_MS] of it for the first step, [SECOND_STEP_MS]
 * for the second. One stall takes it all back, and the step it happened on is not tried again for [CAP_MS], so a
 * provider that only just keeps up is not made to stall again and again to find the same thing out.
 *
 * Pure rules on a clock and a store it is handed; only a hash of a server's name is kept.
 */
internal class StartBuffer(
    saved: String,
    private val now: () -> Long,
    private val save: (String) -> Unit,
) {
    private class Server(var cleanMs: Long, var cap: Int, var stalledAt: Long)

    private val servers = LinkedHashMap<String, Server>()
    private var lastUrl: String? = null
    private var lastKey = ""

    init {
        saved.split(SEP).forEach { row ->
            val f = row.split(FIELD)
            val clean = f.getOrNull(1)?.toLongOrNull()
            val cap = f.getOrNull(2)?.toIntOrNull()
            val at = f.getOrNull(3)?.toLongOrNull()
            if (clean != null && cap != null && at != null) servers[f[0]] = Server(clean, cap, at)
        }
    }

    /** 0: the full buffer; 1 and 2: the shorter ones this server has earned. */
    fun step(url: String): Int = servers[key(url)]?.let(::stepOf) ?: 0

    /** [ms] more of a moving picture from [url]'s server with no stall. */
    fun onPlaying(url: String, ms: Long) {
        if (ms <= 0) return
        val key = key(url)
        val s = servers.remove(key) ?: Server(0, MAX_STEP, 0)
        servers[key] = s // the newest last
        while (servers.size > MAX_SERVERS) servers.remove(servers.keys.first())
        if (s.cleanMs >= SECOND_STEP_MS) return
        val minute = s.cleanMs / SAVE_EVERY_MS
        s.cleanMs += ms
        if (s.cleanMs / SAVE_EVERY_MS != minute) store()
    }

    /** The picture of [url] stopped to load, or the connection dropped. */
    fun onStall(url: String) {
        val s = servers.getOrPut(key(url)) { Server(0, MAX_STEP, 0) }
        s.cap = (stepOf(s) - 1).coerceAtLeast(0)
        s.cleanMs = 0
        s.stalledAt = now()
        store()
    }

    private fun stepOf(s: Server): Int {
        val earned = when {
            s.cleanMs >= SECOND_STEP_MS -> 2
            s.cleanMs >= FIRST_STEP_MS -> 1
            else -> 0
        }
        // A box with no clock yet starts in 1970: a stall "in the future" still counts.
        val capped = s.stalledAt > 0 && now() - s.stalledAt < CAP_MS
        return if (capped) minOf(earned, s.cap) else earned
    }

    private fun store() = save(
        servers.entries.joinToString(SEP) { (k, s) -> listOf(k, s.cleanMs, s.cap, s.stalledAt).joinToString(FIELD) },
    )

    private fun key(url: String): String {
        if (url != lastUrl) {
            val server = url.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
            lastKey = MessageDigest.getInstance(ALGORITHM).digest(server.lowercase().toByteArray())
                .take(HASH_BYTES).joinToString("") { "%02x".format(it) }
            lastUrl = url
        }
        return lastKey
    }

    companion object {
        const val FIRST_STEP_MS = 5 * 60_000L
        const val SECOND_STEP_MS = 30 * 60_000L
        const val CAP_MS = 3 * 24 * 3_600_000L
        private const val MAX_STEP = 2
        private const val MAX_SERVERS = 60
        private const val SAVE_EVERY_MS = 60_000L
        private const val HASH_BYTES = 8
        private const val ALGORITHM = "SHA-256"
        private const val SEP = ","
        private const val FIELD = ":"
        private const val PREFS = "live_start_buffer"
        private const val KEY = "servers"

        /** Sound with no picture for longer than this is seen; under it the two arrive as one. */
        private const val LATE_PICTURE_MS = 700L

        fun pictureLate(afterSoundMs: Long): Boolean = afterSoundMs >= LATE_PICTURE_MS

        /** The buffer for [step], of [full]: three quarters, then half. */
        fun of(full: Int, step: Int): Int = when (step) {
            0 -> full
            1 -> full * 3 / 4
            else -> full / 2
        }

        fun of(context: Context): StartBuffer {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return StartBuffer(prefs.getString(KEY, "").orEmpty(), System::currentTimeMillis) {
                prefs.edit().putString(KEY, it).apply()
            }
        }
    }
}
