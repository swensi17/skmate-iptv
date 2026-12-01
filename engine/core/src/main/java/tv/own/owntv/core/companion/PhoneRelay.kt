package tv.own.owntv.core.companion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tv.own.owntv.core.model.SourceType
import java.net.HttpURLConnection
import java.net.URL

/**
 * A playlist from a phone through the SkMate service, so the phone needs no Wi-Fi of the TV's: the TV takes a
 * six-digit code and shows a QR to [PAGE] with it, the phone sends the playlist with the code, and the TV, waiting
 * on a held request, takes it. A code lives ten minutes and is used once (skmate_pair.py on nutrok, as on LG and
 * Samsung). The TV's own Wi-Fi server stays as the way when the service cannot be reached.
 */
object PhoneRelay {
    /** The page the phone opens. */
    const val PAGE = "https://skmate.uz/add/"
    private const val BASE = "https://nutrokstore.xyz/skmate/tv/pair"

    class Code(val code: String, val secret: String, val untilMs: Long) {
        val pageUrl: String get() = "$PAGE?c=$code"
    }

    sealed interface Wait {
        /** Nothing came this time: ask again. */
        data object Nothing : Wait

        /** The code is over: take a new one. */
        data object Gone : Wait
        data class Got(val payload: CompanionPayload) : Wait
    }

    /** A new code, or null when the service cannot be reached. */
    suspend fun newCode(): Code? = withContext(Dispatchers.IO) {
        runCatching {
            val (status, json) = post("new", JSONObject())
            if (status != HttpURLConnection.HTTP_OK || json == null) return@runCatching null
            val code = json.optString("code")
            val secret = json.optString("secret")
            if (code.isEmpty() || secret.isEmpty()) null else Code(code, secret, json.optLong("until") * MS_PER_SEC)
        }.getOrNull()
    }

    /** One held wait for what the phone sends to [c]. Throws when the service cannot be reached. */
    suspend fun wait(c: Code): Wait = withContext(Dispatchers.IO) {
        val (status, json) = post("wait", JSONObject().put("code", c.code).put("secret", c.secret))
        when {
            status == HttpURLConnection.HTTP_FORBIDDEN -> Wait.Gone
            status != HttpURLConnection.HTTP_OK -> error("pair $status")
            else -> json?.optJSONObject("payload")?.let { p -> toPayload(p)?.let { Wait.Got(it) } }
                ?: if (System.currentTimeMillis() > c.untilMs) Wait.Gone else Wait.Nothing
        }
    }

    /** The service's `{kind: m3u, url, name}` or `{kind: xtream, server, user, password, name}`; anything else is not a playlist. */
    internal fun toPayload(p: JSONObject): CompanionPayload? = when (p.optString("kind")) {
        "m3u" -> p.optString("url").takeIf { it.isNotBlank() }?.let { CompanionPayload(type = SourceType.M3U, name = p.optString("name"), server = it) }
        "xtream" -> p.optString("server").takeIf { it.isNotBlank() }?.let {
            CompanionPayload(type = SourceType.XTREAM, name = p.optString("name"), server = it, user = p.optString("user"), pass = p.optString("password"))
        }
        else -> null
    }

    private fun post(path: String, body: JSONObject): Pair<Int, JSONObject?> {
        val conn = URL("$BASE/$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = conn.responseCode
            val text = runCatching { (if (status < HttpURLConnection.HTTP_BAD_REQUEST) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            return status to text?.let { runCatching { JSONObject(it) }.getOrNull() }
        } finally {
            conn.disconnect()
        }
    }

    private const val MS_PER_SEC = 1000L
    private const val CONNECT_TIMEOUT_MS = 10_000

    /** Longer than the service holds a wait. */
    private const val READ_TIMEOUT_MS = 70_000
}
