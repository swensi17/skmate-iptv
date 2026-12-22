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
 *
 * End to end: each code has its own 32-byte key, given to the phone after the `#` of the QR's address (no browser
 * sends that part to a server). The phone seals the playlist with it (AES-256-GCM, the code as associated data), so
 * the service carries only a sealed box it cannot open, and guessing six digits gives nothing. A computer has no camera
 * for the QR: there the eight signs of [Code.typed] are typed beside the code, and the key is made from them.
 */
object PhoneRelay {
    /** The page the phone opens. */
    const val PAGE = "https://skmate.uz/add/"
    private const val BASE = "https://nutrokstore.xyz/skmate/tv/pair"

    /** [key] null: a code of an older engine, which takes the open way; with a key only a sealed playlist is taken. */
    class Code(val code: String, val secret: String, val untilMs: Long, val key: ByteArray? = null, val typed: String? = null) {
        val pageUrl: String get() = "$PAGE?c=$code" + (key?.let { "#k=${b64(it)}" } ?: "")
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
            if (code.isEmpty() || secret.isEmpty()) {
                null
            } else {
                val random = java.security.SecureRandom()
                val key = ByteArray(KEY_BYTES).also { random.nextBytes(it) }
                val typed = String(CharArray(TYPED_LENGTH) { TYPED_SIGNS[random.nextInt(TYPED_SIGNS.length)] })
                Code(code, secret, json.optLong("until") * MS_PER_SEC, key, typed)
            }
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
                    sent != null -> withContext(Dispatchers.Default) { received(c, sent) }?.let { Wait.Got(it) } ?: Wait.Gone
                    System.currentTimeMillis() > c.untilMs -> Wait.Gone
                    else -> Wait.Nothing
                }
            }
        }
    }

    /**
     * What came to [c] as a playlist, or null. A code with a key takes only a box sealed with that key for that code: an
     * open playlist, another key, another code, a changed byte or anything but a playlist inside is refused. A code
     * without a key takes the open way only.
     */
    internal fun received(c: Code, sent: JSONObject): CompanionPayload? {
        val key = c.key ?: return if (sent.optString("kind") == "enc") null else toPayload(sent)
        if (sent.optString("kind") != "enc") return null
        val nonce = sent.optString("n")
        val box = sent.optString("b")
        val open = runCatching { open(key, c.code, nonce, box) }.getOrNull()
            ?: c.typed?.let { runCatching { open(typedKey(it, c.code), c.code, nonce, box) }.getOrNull() }
            ?: return null
        return runCatching { toPayload(JSONObject(open)) }.getOrNull()
    }

    /** The sealed box's JSON text: AES-256-GCM, 12-byte nonce, the 128-bit tag at the end, "skmate-pair-v1:" + code as AAD. */
    internal fun open(key: ByteArray, code: String, nonce: String, box: String): String {
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"),
            javax.crypto.spec.GCMParameterSpec(GCM_TAG_BITS, unb64(nonce)),
        )
        cipher.updateAAD("$AAD_PREFIX$code".toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(unb64(box)), Charsets.UTF_8)
    }

    /** The sealing key made from the typed one: PBKDF2-SHA256, one block (written out: Android 7 has no such factory). */
    internal fun typedKey(typed: String, code: String): ByteArray {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(typed.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        mac.update("$AAD_PREFIX$code".toByteArray(Charsets.UTF_8))
        var round = mac.doFinal(byteArrayOf(0, 0, 0, 1))
        val out = round.copyOf()
        repeat(TYPED_ROUNDS - 1) {
            round = mac.doFinal(round)
            for (i in out.indices) out[i] = (out[i].toInt() xor round[i].toInt()).toByte()
        }
        return out
    }

    internal fun b64(bytes: ByteArray): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun unb64(text: String): ByteArray = java.util.Base64.getUrlDecoder().decode(text)

    /** A code kept between openings of the window (and app starts): the same QR while it still lives. */
    fun save(prefs: android.content.SharedPreferences, c: Code?) {
        prefs.edit().apply {
            if (c == null) {
                clear()
            } else {
                putString(KEY_CODE, c.code).putString(KEY_SECRET, c.secret).putLong(KEY_UNTIL, c.untilMs)
                c.key?.let { putString(KEY_KEY, b64(it)) }
                putString(KEY_TYPED, c.typed)
            }
        }.apply()
    }

    /** The kept code, when it has at least [minLeftMs] to live. */
    fun restore(prefs: android.content.SharedPreferences, minLeftMs: Long): Code? {
        val code = prefs.getString(KEY_CODE, null) ?: return null
        val secret = prefs.getString(KEY_SECRET, null) ?: return null
        val until = prefs.getLong(KEY_UNTIL, 0L)
        // A kept code without its key is not shown: its QR could not seal anything.
        val key = prefs.getString(KEY_KEY, null)?.let { runCatching { unb64(it) }.getOrNull() } ?: return null
        val typed = prefs.getString(KEY_TYPED, null) ?: return null
        return if (until - System.currentTimeMillis() < minLeftMs) null else Code(code, secret, until, key, typed)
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
    private const val KEY_KEY = "key"
    private const val KEY_TYPED = "typed"
    private const val KEY_BYTES = 32

    /** Letters and digits nobody mixes up when typing them (no I, O, 0, 1). */
    private const val TYPED_SIGNS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val TYPED_LENGTH = 8
    private const val TYPED_ROUNDS = 200_000
    private const val GCM_TAG_BITS = 128
    private const val AAD_PREFIX = "skmate-pair-v1:"
    private const val CONNECT_TIMEOUT_MS = 10_000

    /** Longer than the service holds a wait. */
    private const val READ_TIMEOUT_MS = 70_000
}
