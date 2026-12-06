package tv.own.owntv.core.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The TV's side of the SkMate MCP service (skmate_mcp.py on nutrok). The TV asks for a session, shows its address, and
 * holds a request open; when an AI client calls the address, the service hands the call to that request, the TV
 * runs it and sends the answer back. The TV opens every connection itself, so no port or router setting is needed.
 */
object McpLink {
    private const val BASE = "https://nutrokstore.xyz/skmate/tv/mcp"
    private const val CONNECT_MS = 10_000
    private const val POLL_READ_MS = 40_000
    private const val ORDINARY_READ_MS = 15_000
    private const val MS_PER_SEC = 1000L

    /** [url] is what the user gives to the AI client; [secret] never leaves the TV. */
    class Session(val id: String, val secret: String, val url: String, val untilMs: Long)

    class Call(val id: String, val tool: String, val args: JSONObject)

    sealed interface Poll {
        /** Nothing this time; [aiSeenSecondsAgo] is when an AI client last called, or null if it never did. */
        data class Idle(val aiSeenSecondsAgo: Long?) : Poll
        data class Got(val call: Call, val aiSeenSecondsAgo: Long?) : Poll

        /** The session is over (closed, expired or unknown): ask for a new one. */
        data object Gone : Poll
    }

    /** A new session, or null when the service cannot be reached. */
    suspend fun open(): Session? = withContext(Dispatchers.IO) {
        runCatching {
            val (status, json) = post("new", JSONObject(), ORDINARY_READ_MS)
            if (status != HttpURLConnection.HTTP_OK || json == null) return@runCatching null
            val id = json.optString("id")
            val secret = json.optString("secret")
            val url = json.optString("url")
            if (id.isEmpty() || secret.isEmpty() || !url.startsWith("https://")) {
                null
            } else {
                Session(id, secret, url, json.optLong("until") * MS_PER_SEC)
            }
        }.getOrNull()
    }

    /** One held wait for a call. Throws when the service cannot be reached. */
    suspend fun poll(s: Session): Poll = withContext(Dispatchers.IO) {
        val (status, json) = post("poll", auth(s), POLL_READ_MS)
        when {
            status == HttpURLConnection.HTTP_FORBIDDEN || status == HttpURLConnection.HTTP_NOT_FOUND -> Poll.Gone
            status != HttpURLConnection.HTTP_OK || json == null -> error("mcp poll $status")
            else -> {
                val seen = json.optLong("ai", -1L).takeIf { it >= 0 }
                val call = json.optJSONObject("call")
                if (call == null) {
                    Poll.Idle(seen)
                } else {
                    Poll.Got(Call(call.optString("id"), call.optString("tool"), call.optJSONObject("args") ?: JSONObject()), seen)
                }
            }
        }
    }

    /** The answer to a call. False when the service refused it (the call is over or the session is gone). */
    suspend fun answer(s: Session, callId: String, result: JSONObject): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            post("result", auth(s).put("call", callId).put("result", result), ORDINARY_READ_MS).first == HttpURLConnection.HTTP_OK
        }.getOrDefault(false)
    }

    /** Ends the session at the service. Best effort. */
    suspend fun close(s: Session) = withContext(Dispatchers.IO) {
        runCatching { post("close", auth(s), ORDINARY_READ_MS) }
        Unit
    }

    private fun auth(s: Session) = JSONObject().put("id", s.id).put("secret", s.secret)

    private fun post(path: String, body: JSONObject, readMs: Int): Pair<Int, JSONObject?> {
        val conn = URL("$BASE/$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = CONNECT_MS
            conn.readTimeout = readMs
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val text = (if (status < HttpURLConnection.HTTP_BAD_REQUEST) conn.inputStream else conn.errorStream)
                ?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            return status to runCatching { JSONObject(text) }.getOrNull()
        } finally {
            conn.disconnect()
        }
    }
}
