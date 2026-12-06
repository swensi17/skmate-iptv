package tv.own.owntv.core.mcp

import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Downloads a picture an AI client pointed at, with limits: http(s) only, a size cap, and it must decode as an image. */
internal object McpFetch {
    private const val CONNECT_MS = 8_000
    private const val READ_MS = 12_000
    const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    private const val MAX_URL_CHARS = 1000

    fun validUrl(url: String): Boolean =
        url.length <= MAX_URL_CHARS && (url.startsWith("https://") || url.startsWith("http://")) && !url.any { it.isWhitespace() }

    /** The picture's bytes, or null when the address does not answer, is too big or is not an image. */
    suspend fun image(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!validUrl(url)) return@withContext null
        runCatching {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = CONNECT_MS
                conn.readTimeout = READ_MS
                conn.setRequestProperty("User-Agent", "SkMate-IPTV")
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                if (conn.contentLengthLong > MAX_IMAGE_BYTES) return@runCatching null
                val bytes = conn.inputStream.use { readCapped(it) } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                bytes.takeIf { bounds.outWidth > 0 && bounds.outHeight > 0 }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun readCapped(input: java.io.InputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_IMAGE_BYTES) return null
        }
        return out.toByteArray()
    }

    private const val BUFFER = 16 * 1024
}
