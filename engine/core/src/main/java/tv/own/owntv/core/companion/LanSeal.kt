package tv.own.owntv.core.companion

import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * How the phone's page and the TV close what they send each other: AES-256-GCM with a key made by HKDF-SHA-256 from the
 * key in the QR. The same on LG and Samsung and in the page's seal.js; the examples both sides are tested with are in
 * src/test/resources/lan: test-vectors.json is made here, web-examples.json by the web app.
 */
internal object LanSeal {
    /** What a key is made for: the same key of the QR never closes two different things. */
    const val SEND = "skmate-lan-v1"
    const val TAKE = "skmate-lan-v1 tv"

    private const val VERSION = 1
    private const val KEY_BYTES = 32
    private const val ID_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private const val CIPHER_KEY_BYTES = 32
    private const val BITS = 8
    private const val LENGTH_BYTES = 4
    private const val HMAC = "HmacSHA256"
    private val random = SecureRandom()

    /** A new key for one window: 256 random bits, in the letters an address takes after its `#`. */
    fun newKey(): String = b64(randomBytes(KEY_BYTES))

    /** What the phone puts into `X-Skmate-Key`: it names the key and does not give it away. */
    fun id(key: String): String =
        b64(MessageDigest.getInstance("SHA-256").digest("skmate-lan-v1:$key".toByteArray()).copyOf(ID_BYTES))

    /** HKDF-SHA-256 of the bytes [key] stands for, with an empty salt; one block, so [size] is at most 32. */
    fun derive(key: String, info: String, size: Int = CIPHER_KEY_BYTES): ByteArray {
        val prk = hmac(ByteArray(CIPHER_KEY_BYTES), Base64.getUrlDecoder().decode(key))
        return hmac(prk, info.toByteArray() + 1.toByte()).copyOf(size)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance(HMAC).apply { init(SecretKeySpec(key, HMAC)) }.doFinal(data)

    /** `{"v":1,"iv":…,"data":…}` around [plain]. */
    fun box(key: String, info: String, plain: String): String {
        val iv = randomBytes(IV_BYTES)
        return JSONObject().put("v", VERSION).put("iv", b64(iv)).put("data", b64(run(Cipher.ENCRYPT_MODE, key, info, iv, plain.toByteArray()))).toString()
    }

    /** What is inside such a box, or null: another key, a changed byte, or no box at all. */
    fun unbox(key: String, info: String, body: String): String? = try {
        val json = JSONObject(body)
        val iv = Base64.getUrlDecoder().decode(json.getString("iv"))
        if (json.getInt("v") != VERSION || iv.size != IV_BYTES) null
        else String(run(Cipher.DECRYPT_MODE, key, info, iv, Base64.getUrlDecoder().decode(json.getString("data"))))
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    }

    /** A file and what is said about it, closed as bytes: the iv, then `[length of the JSON][JSON][file]` sealed. */
    fun closeFile(key: String, info: String, about: JSONObject, file: ByteArray): ByteArray {
        val iv = randomBytes(IV_BYTES)
        val header = about.toString().toByteArray()
        val plain = ByteBuffer.allocate(LENGTH_BYTES + header.size + file.size).putInt(header.size).put(header).put(file).array()
        return iv + run(Cipher.ENCRYPT_MODE, key, info, iv, plain)
    }

    /** The opposite of [closeFile], or null when it does not open. */
    fun openFile(key: String, info: String, body: ByteArray): LanMail? = try {
        if (body.size < IV_BYTES + TAG_BYTES + LENGTH_BYTES) {
            null
        } else {
            val plain = run(Cipher.DECRYPT_MODE, key, info, body.copyOf(IV_BYTES), body, IV_BYTES)
            val length = ByteBuffer.wrap(plain).getInt()
            val file = LENGTH_BYTES + length
            if (length < 0 || file < 0 || file > plain.size) null
            else LanMail(JSONObject(String(plain, LENGTH_BYTES, length)), LanFile(plain, file))
        }
    } catch (_: JSONException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    }

    private fun run(mode: Int, key: String, info: String, iv: ByteArray, data: ByteArray, from: Int = 0): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, SecretKeySpec(derive(key, info), "AES"), GCMParameterSpec(TAG_BYTES * BITS, iv))
        return cipher.doFinal(data, from, data.size - from)
    }

    fun b64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)
}

/** A file the phone sent: the bytes of [all] from [from] on, not copied, since it can be many megabytes. */
internal class LanFile(private val all: ByteArray, private val from: Int) {
    val size: Int get() = all.size - from
    fun writeTo(file: java.io.File) = file.outputStream().use { it.write(all, from, size) }
    fun bytes(): ByteArray = all.copyOfRange(from, all.size)
}

/** What came from the phone, opened: the fields it filled in and the file it chose, if any. */
internal class LanMail(val fields: JSONObject, val file: LanFile? = null)
