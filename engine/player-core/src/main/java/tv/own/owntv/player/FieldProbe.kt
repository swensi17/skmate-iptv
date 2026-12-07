package tv.own.owntv.player

import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Reads the start of one segment of an HLS channel to learn whether it is coded as fields ([FieldCoding]). Only HLS:
 * a segment is a request like any other the player makes, while a second connection to a plain TS stream can take
 * the place of the one playing on a provider that allows one. Blocking: call it off the interface thread.
 */
internal class FieldProbe(private val client: OkHttpClient) {

    @Volatile private var call: okhttp3.Call? = null

    /** Drops the request in flight: the channel it asks about is being left. */
    fun cancel() { call?.cancel() }

    fun probe(url: String, userAgent: String, headers: Map<String, String>): FieldCoding.Scan = runCatching {
        var playlistUrl = url
        var text = fetchText(playlistUrl, userAgent, headers) ?: return FieldCoding.Scan.UNKNOWN
        if (!text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith(HLS_HEADER)) return FieldCoding.Scan.UNKNOWN
        if (STREAM_INF in text) {
            val variant = firstVariant(text) ?: return FieldCoding.Scan.UNKNOWN
            playlistUrl = resolve(playlistUrl, variant)
            text = fetchText(playlistUrl, userAgent, headers) ?: return FieldCoding.Scan.UNKNOWN
        }
        val segment = mediaSegment(text) ?: return FieldCoding.Scan.UNKNOWN
        val bytes = fetchBytes(resolve(playlistUrl, segment), userAgent, headers, SEGMENT_BYTES)
            ?: return FieldCoding.Scan.UNKNOWN
        FieldCoding.scanTs(bytes)
    }.getOrDefault(FieldCoding.Scan.UNKNOWN)

    private fun fetchText(url: String, agent: String, headers: Map<String, String>): String? =
        fetchBytes(url, agent, headers, PLAYLIST_BYTES)?.toString(Charsets.UTF_8)

    private fun fetchBytes(url: String, agent: String, headers: Map<String, String>, limit: Int): ByteArray? {
        val request = Request.Builder().url(url).header("User-Agent", agent).apply {
            headers.forEach { (k, v) -> if (!k.equals("User-Agent", ignoreCase = true)) header(k, v) }
        }.build()
        client.newCall(request).also { call = it }.execute().use { response ->
            if (!response.isSuccessful) return null
            val source = response.body?.byteStream() ?: return null
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(BUFFER)
            while (out.size() < limit) {
                val n = source.read(buf, 0, minOf(buf.size, limit - out.size()))
                if (n < 0) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    companion object {
        private const val HLS_HEADER = "#EXTM3U"
        private const val STREAM_INF = "#EXT-X-STREAM-INF"
        private const val PLAYLIST_BYTES = 256 * 1024
        private const val SEGMENT_BYTES = 512 * 1024
        private const val BUFFER = 16 * 1024

        /** The first variant of a master playlist. */
        fun firstVariant(master: String): String? {
            val lines = master.lineSequence().map { it.trim() }.toList()
            val at = lines.indexOfFirst { it.startsWith(STREAM_INF) }
            if (at < 0) return null
            return lines.drop(at + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
        }

        /**
         * The newest segment of a media playlist, or null when it cannot be read as plain TS: encrypted, or
         * fragmented MP4.
         */
        fun mediaSegment(playlist: String): String? {
            val lines = playlist.lineSequence().map { it.trim() }.toList()
            val encrypted = lines.any { it.startsWith("#EXT-X-KEY") && !it.contains("METHOD=NONE") }
            if (encrypted || lines.any { it.startsWith("#EXT-X-MAP") }) return null
            return lines.lastOrNull { it.isNotEmpty() && !it.startsWith("#") }
        }

        fun resolve(base: String, ref: String): String = java.net.URI(base).resolve(ref.replace(" ", "%20")).toString()
    }
}
