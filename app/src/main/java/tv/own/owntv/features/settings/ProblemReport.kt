package tv.own.owntv.features.settings

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.koin.core.context.GlobalContext
import tv.own.owntv.player.PlaybackErrorLog

/**
 * The problem report a person sends by hand: the local error log, cleaned of anything private, and the
 * short code the server answers with, which they tell the author in chat. Nothing leaves on its own.
 */
object ProblemReport {
    private const val ENDPOINT = "https://nutrokstore.xyz/skmate/tv/report/new"
    private const val MAX_CHARS = 60_000
    private const val TIMEOUT_MS = 20_000L

    private val URL = Regex("(?i)\\b([a-z][a-z0-9+.-]*)://[^\\s\"'<>)\\]]+")
    private val SECRET = Regex(
        "(?i)\\b(username|password|passwd|user|pass|token|api[_-]?key|key|secret|mac|auth|authorization|signature)" +
            "(\\s*[=:]\\s*)(\"[^\"]*\"|'[^']*'|[^\\s&,;]+)",
    )

    /** Every link cut to its host, every login, password, key or token erased. */
    fun redact(text: String): String {
        val cut = URL.replace(text) { m ->
            val scheme = m.groupValues[1]
            val rest = m.value.substringAfter("://").substringBefore('/').substringAfterLast('@')
            val host = rest.takeWhile { it != '?' && it != '#' }
            "$scheme://$host"
        }
        return SECRET.replace(cut) { "${it.groupValues[1]}${it.groupValues[2]}***" }
    }

    /** The text that would be sent: cleaned, without channel names, cut to the server's limit. */
    fun text(context: Context): String =
        redact(PlaybackErrorLog.reportText(context, withTitles = false)).take(MAX_CHARS)

    /** Sends [text]; returns the code the server gave, or null when it did not go through. */
    fun send(text: String): String? = runCatching {
        val base = GlobalContext.get().get<OkHttpClient>()
        val client = base.newBuilder()
            .callTimeout(TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val body = JSONObject().put("text", text.take(MAX_CHARS)).toString()
            .toRequestBody("application/json".toMediaType())
        client.newCall(Request.Builder().url(ENDPOINT).post(body).build()).execute().use { r ->
            if (!r.isSuccessful) return null
            JSONObject(r.body?.string().orEmpty()).optString("code").takeIf { it.isNotBlank() }
        }
    }.getOrNull()
}
