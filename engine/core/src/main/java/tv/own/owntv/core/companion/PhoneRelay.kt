package tv.own.owntv.core.companion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import tv.own.owntv.core.model.SourceType
import java.net.HttpURLConnection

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

    /**
     * [key] null: a code of an older engine, which takes the open way; with a key only a sealed playlist is taken.
     * [plain]: taken over plain HTTP, since HTTPS gave no answer here (an old box without today's roots, a network that
     * drops it): only for what is sealed with [key], and never with the short [typed] key.
     * [way]: the address that gave the code; only there the phone's playlist comes, so the QR names it.
     */
    class Code(
        val code: String,
        val secret: String,
        val untilMs: Long,
        val key: ByteArray? = null,
        val typed: String? = null,
        val plain: Boolean = false,
        val way: RelayWay = RelayWay.FIRST,
    ) {
        val pageUrl: String
            get() {
                val at = if (way.id == RelayWay.FIRST.id) "" else "&s=${way.id}"
                // f=1: this app takes a file as well, so the page offers it. A file is only taken sealed.
                return "$PAGE?c=$code$at" + (key?.let { "&f=1#k=${b64(it)}" } ?: "")
            }
    }

    sealed interface Wait {
        /** Nothing came this time: ask again. */
        data object Nothing : Wait

        /** The code is over: take a new one. */
        data object Gone : Wait
        data class Got(val payload: CompanionPayload) : Wait

        /** A playlist file: the list, or why it was not taken. The code is used up either way. */
        class GotFile(val file: PhoneFile) : Wait
    }

    /** The app's client with the waits of a held request: it carries the app's own roots, proxy and DNS. */
    fun client(shared: okhttp3.OkHttpClient): okhttp3.OkHttpClient = shared.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        .readTimeout(HOLD_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Asks an address for a new code: the status and the JSON of its answer. */
    internal fun interface Ask {
        suspend fun new(way: RelayWay, plain: Boolean): Pair<Int, JSONObject?>
    }

    /**
     * One round over every address, or null when none gives a code. They are asked [STEP_MS] apart, the known ones first
     * and then those the site's list adds ([fresh]), and the first code is taken: one closed address costs a second.
     */
    internal suspend fun newCode(known: List<RelayWay>, fresh: suspend () -> List<RelayWay>, ask: Ask): Code? = channelFlow {
        startAll(known, ask)
        launch { startAll(fresh() - known.toSet(), ask) }
    }.firstOrNull()

    private fun ProducerScope<Code>.startAll(ways: List<RelayWay>, ask: Ask) = ways.forEachIndexed { place, way ->
        launch {
            delay(place * STEP_MS)
            codeAt(way, ask)?.let { send(it) }
        }
    }

    /**
     * Over HTTPS and then over plain HTTP (see [Code.plain]). A silent address has [ANSWER_MS] a try; a refused one, as a
     * certificate an old box does not know, goes on at once.
     */
    private suspend fun codeAt(way: RelayWay, ask: Ask): Code? {
        for (plain in listOf(false, true)) {
            val answer = try {
                withTimeoutOrNull(ANSWER_MS) { ask.new(way, plain) }
            } catch (_: java.io.IOException) {
                null
            }
            answer?.let { codeOf(it, plain, way, System.currentTimeMillis()) }?.let { return it }
        }
        return null
    }

    /**
     * A new code, however long the service stays out of reach. A TV just switched on has no network for its first
     * seconds and every try is refused at once, so the next ones follow closely and only then get rarer.
     * [onMiss]: no code after [MISS_MS], or none at any address, so the screen can offer the other way meanwhile.
     */
    suspend fun codeOnceReachable(client: okhttp3.OkHttpClient, ways: RelayWays, onMiss: () -> Unit): Code = withContext(Dispatchers.IO) {
        val fresh = suspend { runCatchingIo { get(client, RelayWays.LIST) }?.let(ways::came).orEmpty() }
        codeOnceReachable(ways::known, fresh, onMiss) { way, plain -> post(client, way.url(plain), "new", JSONObject()) }
            .also { ways.answered(it.way) }
    }

    internal suspend fun codeOnceReachable(
        known: () -> List<RelayWay>,
        fresh: suspend () -> List<RelayWay>,
        onMiss: () -> Unit,
        ask: Ask,
    ): Code = coroutineScope {
        val missed = launch {
            delay(MISS_MS)
            onMiss()
        }
        var pause = FIRST_PAUSE_MS
        var code = newCode(known(), fresh, ask)
        missed.cancel()
        while (code == null) {
            onMiss()
            delay(pause)
            pause = (pause * 2).coerceAtMost(LAST_PAUSE_MS)
            code = newCode(known(), fresh, ask)
        }
        code
    }

    private fun codeOf(answer: Pair<Int, JSONObject?>, plain: Boolean, way: RelayWay, now: Long): Code? {
        val json = answer.second?.takeIf { answer.first == HttpURLConnection.HTTP_OK } ?: return null
        val code = json.optString("code").ifEmpty { return null }
        val secret = json.optString("secret").ifEmpty { return null }
        val random = java.security.SecureRandom()
        val key = ByteArray(KEY_BYTES).also { random.nextBytes(it) }
        // The short key is not for a line others can listen to: it could be guessed from what was heard.
        val typed = if (plain) null else String(CharArray(TYPED_LENGTH) { TYPED_SIGNS[random.nextInt(TYPED_SIGNS.length)] })
        return Code(code, secret, lifeEnd(json.optLong("until") * MS_PER_SEC, now), key, typed, plain, way)
    }

    /** When the code ends by this device's clock: on a TV whose clock is off, ten minutes from [now]. */
    internal fun lifeEnd(until: Long, now: Long): Long = if (until - now in MIN_LIFE_MS..2 * LIFE_MS) until else now + LIFE_MS

    /**
     * One held wait for what the phone sends to [c]. Throws when the service cannot be reached. Cancelled (the window
     * closed), the request is dropped at once: a playlist the phone sends later then waits for the next one, instead of
     * going to a request nobody reads.
     */
    suspend fun wait(client: okhttp3.OkHttpClient, c: Code): Wait {
        val (status, json) = post(client, c.way.url(c.plain && c.key != null), "wait", JSONObject().put("code", c.code).put("secret", c.secret))
        return when {
            status == HttpURLConnection.HTTP_FORBIDDEN -> Wait.Gone
            status != HttpURLConnection.HTTP_OK -> error("pair $status")
            else -> {
                val sent = json?.optJSONObject("payload")
                when {
                    // Something came that is not a playlist this TV takes: the service would hand it out again at
                    // once, so the code is done with and a new one is taken, rather than asking again in a loop.
                    sent != null -> withContext(Dispatchers.Default) {
                        receivedFile(c, sent)?.let { Wait.GotFile(it) } ?: received(c, sent)?.let { Wait.Got(it) }
                    } ?: Wait.Gone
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
        val open = unseal(key, c, sent) ?: return null
        return runCatching { toPayload(JSONObject(open)) }.getOrNull()
    }

    /**
     * A playlist file, or null when something else came. The service has a kind for large things, "backup": its text is
     * the JSON of a sealed box, the same as [received] opens, and without a key nothing is taken from it.
     */
    internal fun receivedFile(c: Code, sent: JSONObject): PhoneFile? {
        val key = c.key?.takeIf { sent.optString("kind") == "backup" } ?: return null
        return runCatching {
            val box = JSONObject(sent.optString("text"))
            if (box.optInt("sealed") != 1) null else unseal(key, c, box)?.let { PhoneFile.of(JSONObject(it)) }
        }.getOrNull()
    }

    /** What is in the box `{n, b}`, opened with the QR's key or the one typed on a computer. */
    private fun unseal(key: ByteArray, c: Code, sealed: JSONObject): String? {
        val nonce = sealed.optString("n")
        val box = sealed.optString("b")
        return runCatching { open(key, c.code, nonce, box) }.getOrNull()
            ?: c.typed?.let { runCatching { open(typedKey(it, c.code), c.code, nonce, box) }.getOrNull() }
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
                putBoolean(KEY_PLAIN, c.plain)
                putString(KEY_WAY, c.way.id).putString(KEY_WAY_BASE, c.way.base)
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
        val plain = prefs.getBoolean(KEY_PLAIN, false)
        val typed = prefs.getString(KEY_TYPED, null)
        if (typed == null && !plain) return null
        // Kept by a version that knew one address only: the code is of that one.
        val base = prefs.getString(KEY_WAY_BASE, null)
        val way = prefs.getString(KEY_WAY, null)?.let { id -> base?.let { RelayWay(id, it) } } ?: RelayWay.FIRST
        return if (until - System.currentTimeMillis() < minLeftMs) null else Code(code, secret, until, key, typed, plain, way)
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

    private suspend fun post(client: okhttp3.OkHttpClient, base: String, path: String, body: JSONObject): Pair<Int, JSONObject?> {
        val sent = body.toString().toRequestBody("application/json".toMediaType())
        val (status, text) = answer(client, okhttp3.Request.Builder().url("$base/$path").post(sent).build())
        return status to text?.let { runCatching { JSONObject(it) }.getOrNull() }
    }

    private suspend fun get(client: okhttp3.OkHttpClient, url: String): String? = withTimeoutOrNull(ANSWER_MS) {
        val (status, text) = answer(client, okhttp3.Request.Builder().url(url).build())
        text?.takeIf { status == HttpURLConnection.HTTP_OK }
    }

    private suspend fun runCatchingIo(block: suspend () -> String?): String? = try {
        block()
    } catch (_: java.io.IOException) {
        null
    }

    /** One request that a cancelled caller stops at once: the call is cancelled, its socket closed under the held read. */
    private suspend fun answer(client: okhttp3.OkHttpClient, request: okhttp3.Request): Pair<Int, String?> =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    cont.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val text = response.use { runCatching { it.body?.string() }.getOrNull() }
                    cont.resumeWith(Result.success(response.code to text))
                }
            })
        }

    private const val MS_PER_SEC = 1000L
    private const val KEY_CODE = "code"
    private const val KEY_SECRET = "secret"
    private const val KEY_UNTIL = "until"
    private const val KEY_KEY = "key"
    private const val KEY_TYPED = "typed"
    private const val KEY_PLAIN = "plain"
    private const val KEY_WAY = "way"
    private const val KEY_WAY_BASE = "way_base"
    private const val KEY_BYTES = 32

    /** Letters and digits nobody mixes up when typing them (no I, O, 0, 1). */
    private const val TYPED_SIGNS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val TYPED_LENGTH = 8
    private const val TYPED_ROUNDS = 200_000
    private const val GCM_TAG_BITS = 128
    private const val AAD_PREFIX = "skmate-pair-v1:"
    private const val CONNECT_TIMEOUT_MS = 10_000L

    /** The service answers a new code at once: a network that drops the request says nothing at all. */
    private const val ANSWER_MS = 7_000L

    /** An address that is open answers within this, so the next one is asked only where it does not. */
    private const val STEP_MS = 1_000L

    /** How long the screen waits for a code before it shows the way over the TV's own Wi-Fi. */
    private const val MISS_MS = 4_000L
    private const val FIRST_PAUSE_MS = 2_000L
    private const val LAST_PAUSE_MS = 30_000L

    /** Longer than the service holds a wait (25 s). */
    private const val HOLD_MS = 45_000L

    /** How long the service keeps a code. */
    private const val LIFE_MS = 600_000L
    private const val MIN_LIFE_MS = 60_000L
}
