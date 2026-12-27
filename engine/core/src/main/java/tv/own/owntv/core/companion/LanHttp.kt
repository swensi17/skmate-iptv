package tv.own.owntv.core.companion

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.Socket

internal class LanRequest(val method: String, val path: String, val headers: Map<String, String>)

internal class LanReply(val status: Int, val body: ByteArray = ByteArray(0), val type: String = JSON) {
    companion object {
        const val JSON = "application/json; charset=utf-8"
        const val HTML = "text/html; charset=utf-8"
        const val BYTES = "application/octet-stream"
        fun json(status: Int, json: JSONObject) = LanReply(status, json.toString().toByteArray())
    }
}

/** As much HTTP as one small page needs: one request on a connection, every length bounded. */
internal object LanHttp {
    private const val MAX_LINE = 8 * 1024
    private const val MAX_HEADERS = 64
    private const val PARTS = 3
    private const val CHUNK = 16 * 1024

    /** An unread rest of a request makes the system cut the line, and the phone never hears the answer. */
    private const val MAX_UNREAD = 1024 * 1024
    private const val UNREAD_MS = 1_000

    /** The request's first line and headers, or null when it is no such thing. */
    fun read(input: BufferedInputStream): LanRequest? {
        val first = line(input)?.split(' ')?.takeIf { it.size == PARTS } ?: return null
        val headers = HashMap<String, String>()
        for (n in 0..MAX_HEADERS) {
            val line = line(input) ?: return null
            if (line.isEmpty()) return LanRequest(first[0], first[1].substringBefore('?'), headers)
            val colon = line.indexOf(':')
            if (colon > 0 && headers.put(line.substring(0, colon).trim().lowercase(), line.substring(colon + 1).trim()) != null) return null
        }
        return null
    }

    /** The body, or null when it is longer than [limit]; one that does not say its length is empty. */
    fun body(request: LanRequest, input: BufferedInputStream, limit: Int): ByteArray? {
        val length = request.headers["content-length"]?.toLongOrNull() ?: 0L
        if (length !in 0..limit) return null
        val out = ByteArray(length.toInt())
        var at = 0
        while (at < out.size) {
            val read = input.read(out, at, minOf(CHUNK, out.size - at))
            if (read <= 0) throw EOFException()
            at += read
        }
        return out
    }

    fun answer(client: Socket, input: BufferedInputStream, reply: LanReply) {
        val head = "HTTP/1.1 ${reply.status} ${if (reply.status == java.net.HttpURLConnection.HTTP_OK) "OK" else "Refused"}\r\n" +
            "Content-Type: ${reply.type}\r\nContent-Length: ${reply.body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n" +
            "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: $POLICY\r\n\r\n"
        client.getOutputStream().apply {
            write(head.toByteArray())
            write(reply.body)
            flush()
        }
        try {
            client.shutdownOutput()
            client.soTimeout = UNREAD_MS
            val rest = ByteArray(CHUNK)
            var left = MAX_UNREAD
            while (left > 0) {
                val read = input.read(rest)
                if (read < 0) break
                left -= read
            }
        } catch (_: IOException) {
            // The answer has gone out; the rest does not matter.
        }
    }

    private fun line(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val next = input.read()
            if (next < 0 || out.size() > MAX_LINE) return null
            if (next == '\n'.code) return out.toString(Charsets.UTF_8.name()).removeSuffix("\r")
            out.write(next)
        }
    }

    /** The page may run what is written in it and talk to the TV it came from, and nothing else. */
    private const val POLICY = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; " +
        "base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
}
