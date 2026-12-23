package tv.own.owntv.player

import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A finished video listed as a channel: a concert or a film as an HLS playlist with an end mark, or a plain file.
 * It has a length and can be wound, unlike a live stream, whose window a player may also report as a length.
 *
 * Keeps where the video is. A seek shows at once and stays shown until the player gets there: libVLC goes on
 * telling the old time for a while, and a row of presses counted from that would move back and forth.
 */
internal class FinishedVideoClock(private val now: () -> Long) {
    var lengthMs = 0L
        private set
    var positionMs = 0L
        private set
    private var aimedAt = 0L

    val known: Boolean get() = lengthMs > 0L

    fun reset() { lengthMs = 0L; positionMs = 0L; aimedAt = 0L }

    fun learn(length: Long) { lengthMs = length }

    /** Moves by [deltaMs] from the place shown; returns where to seek. */
    fun seekBy(deltaMs: Long): Long {
        positionMs = (positionMs + deltaMs).coerceIn(0L, (lengthMs - END_ROOM_MS).coerceAtLeast(0L))
        aimedAt = now()
        return positionMs
    }

    /** The player says it is at [ms]; returns the place to show. */
    fun onTime(ms: Long): Long {
        val waiting = aimedAt > 0L && now() - aimedAt < AIM_HOLD_MS && kotlin.math.abs(ms - positionMs) > AIM_NEAR_MS
        if (!waiting) { aimedAt = 0L; positionMs = ms.coerceAtLeast(0L) }
        return positionMs
    }

    /** Where a dropped connection or a change of player goes on from; 0 is the start. */
    fun resumeAt(): Long {
        val at = if (known && positionMs >= RESUME_FROM_MS) positionMs else 0L
        if (at > 0L) aimedAt = now()
        return at
    }

    /** The stream ended: at the end of the video, not somewhere in the middle, where the connection was cut. */
    fun atEnd(): Boolean = known && positionMs >= lengthMs - END_NEAR_MS

    fun restart() { positionMs = 0L; aimedAt = 0L }

    companion object {
        /** Shorter than this is no video to wind: a clip shown while a channel is off the air. */
        const val MIN_LENGTH_MS = 60_000L
        private const val END_ROOM_MS = 3_000L
        private const val END_NEAR_MS = 15_000L
        private const val RESUME_FROM_MS = 5_000L
        private const val AIM_HOLD_MS = 10_000L
        private const val AIM_NEAR_MS = 4_000L
    }
}

/**
 * Asks the server whether an address the player gave a length for is a finished video. Only then: a true live channel
 * mostly has no length, and is never asked about. Blocking: call it off the interface thread.
 */
internal object FinishedVideo {

    /** Null when the server did not say. */
    fun ask(client: OkHttpClient, url: String, agent: String, headers: Map<String, String>): Boolean? {
        val (text, sized) = fetch(client, url, agent, headers) ?: return null
        if (text == null) return sized
        val variant = FieldProbe.firstVariant(text) ?: return finishedManifest(text)
        val media = fetch(client, FieldProbe.resolve(url, variant), agent, headers)?.first ?: return null
        return finishedManifest(media)
    }

    /** An HLS media playlist or a DASH manifest: whether nothing will be added to it any more. */
    fun finishedManifest(text: String): Boolean = if (isHls(text)) {
        text.lineSequence().any { it.startsWith(HLS_END) || it.startsWith(HLS_VOD) }
    } else {
        DASH_ROOT in text && !DASH_LIVE.containsMatchIn(text)
    }

    fun isManifest(head: String): Boolean = isHls(head) || DASH_ROOT in head

    private fun isHls(text: String) = text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith(HLS_HEADER)

    /** The text of a manifest, or null for a plain file; and whether the answer has a size. */
    private fun fetch(
        client: OkHttpClient,
        url: String,
        agent: String,
        headers: Map<String, String>,
    ): Pair<String?, Boolean>? {
        val request = Request.Builder().url(url).header("User-Agent", agent).apply {
            headers.forEach { (k, v) -> if (!k.equals("User-Agent", ignoreCase = true)) header(k, v) }
        }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val source = response.body.source()
            source.request(HEAD_BYTES)
            if (!isManifest(source.buffer.clone().readUtf8())) return null to (response.body.contentLength() > 0)
            source.request(MANIFEST_BYTES)
            return source.buffer.clone().readUtf8() to true
        }
    }

    private const val HEAD_BYTES = 1_024L

    /** A film's playlist lists every segment, thousands of them, and the end mark comes last. */
    private const val MANIFEST_BYTES = 4L * 1024 * 1024
    private const val HLS_HEADER = "#EXTM3U"
    private const val HLS_END = "#EXT-X-ENDLIST"
    private const val HLS_VOD = "#EXT-X-PLAYLIST-TYPE:VOD"
    private const val DASH_ROOT = "<MPD"
    private val DASH_LIVE = Regex("type\\s*=\\s*[\"']dynamic")
}
