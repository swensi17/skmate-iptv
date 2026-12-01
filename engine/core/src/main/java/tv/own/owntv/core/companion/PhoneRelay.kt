package tv.own.owntv.core.companion

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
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

    /**
     * One held wait for what the phone sends to [c]. Throws when the service cannot be reached. Cancelled (the window
     * closed), the request is dropped at once: a playlist the phone sends later then waits for the next one, instead of
     * going to a request nobody reads.
     */
    suspend fun wait(c: Code): Wait {
        val (status, json) = postCancellable("wait", JSONObject().put("code", c.code).put("secret", c.secret))
        return when {
            status == HttpURLConnection.HTTP_FORBIDDEN -> Wait.Gone
            status != HttpURLConnection.HTTP_OK -> error("pair $status")
            else -> {
                val sent = json?.optJSONObject("payload")
                when {
                    // Something came that is not a playlist this TV takes: the service would hand it out again at
                    // once, so the code is done with and a new one is taken, rather than asking again in a loop.
                    sent != null -> toPayload(sent)?.let { Wait.Got(it) } ?: Wait.Gone
                    System.currentTimeMillis() > c.untilMs -> Wait.Gone
                    else -> Wait.Nothing
                }
            }
        }
    }

    /** A code kept between openings of the window (and app starts): the same QR while it still lives. */
    fun save(prefs: android.content.SharedPreferences, c: Code?) {
        prefs.edit().apply {
            if (c == null) clear() else putString(KEY_CODE, c.code).putString(KEY_SECRET, c.secret).putLong(KEY_UNTIL, c.untilMs)
        }.apply()
    }

    /** The kept code, when it has at least [minLeftMs] to live. */
    fun restore(prefs: android.content.SharedPreferences, minLeftMs: Long): Code? {
        val code = prefs.getString(KEY_CODE, null) ?: return null
        val secret = prefs.getString(KEY_SECRET, null) ?: return null
        val until = prefs.getLong(KEY_UNTIL, 0L)
        return if (until - System.currentTimeMillis() < minLeftMs) null else Code(code, secret, until)
    }

    /** The service's `{kind: m3u, url, name}` or `{kind: xtream, server, user, password, name}`; anything else is not a playlist. */
    internal fun toPayload(p: JSONObject): CompanionPayload? = when (p.optString("kind")) {
        // Rubbish (not an address, an empty login) never reaches the form: it reads as nothing sent.
        "m3u" -> PlaylistInput.url(p.optString("url"))?.let { CompanionPayload(type = SourceType.M3U, name = PlaylistInput.name(p.optString("name")), server = it) }
        "xtream" -> {
            val server = PlaylistInput.url(p.optString("server"))
            val user = PlaylistInput.login(p.optString("user"))
            val pass = PlaylistInput.login(p.optString("password"))
            if (server == null || user == null || pass == null) {
                null
            } else {
                CompanionPayload(type = SourceType.XTREAM, name = PlaylistInput.name(p.optString("name")), server = server, user = user, pass = pass)
            }
        }
        else -> null
    }

    /** [post] that a cancelled caller stops at once: the call is cancelled, its socket closed under the held read. */
    private suspend fun postCancellable(path: String, body: JSONObject): Pair<Int, JSONObject?> =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val call = waitClient.newCall(
                okhttp3.Request.Builder().url("$BASE/$path")
                    .post(body.toString().toRequestBody("application/json".toMediaType())).build(),
            )
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    cont.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val text = response.use { runCatching { it.body?.string() }.getOrNull() }
                    cont.resumeWith(Result.success(response.code to text?.let { runCatching { JSONObject(it) }.getOrNull() }))
                }
            })
        }

    private val waitClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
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
    private const val KEY_CODE = "code"
    private const val KEY_SECRET = "secret"
    private const val KEY_UNTIL = "until"
    private const val CONNECT_TIMEOUT_MS = 10_000

    /** Longer than the service holds a wait. */
    private const val READ_TIMEOUT_MS = 70_000
}
