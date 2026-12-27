package tv.own.owntv.features.drm

import java.io.File
import java.io.FileOutputStream
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import org.json.JSONObject

/** What the app and the page say to each other ([DrmSay], [DrmAsk]). Goes up when the one no longer fits the other. */
internal const val DRM_BRIDGE = 1

/** The number of the page inside the app: assets/drm/page.json. */
internal const val DRM_PAGE = 2

private const val JS = "drm.js"
private const val WHAT = "lite-android"

/** A page is some 130 KB; anything far beyond it is not one. */
private const val SIZE_MAX = 1_000_000

/** A page on the site: its script alone, the frame around it (and the page's policy in it) is always the app's own. */
internal data class DrmRelease(
    val page: Int,
    val bridgeMin: Int,
    val bridgeMax: Int,
    val size: Int,
    val sha256: String,
) {
    fun fits(): Boolean = DRM_BRIDGE in bridgeMin..bridgeMax

    fun whole(bytes: ByteArray): Boolean = bytes.size == size && bytes.toByteString().sha256().hex() == sha256

    companion object {
        /**
         * The release in a signed text { payload, sig }, or null when it is not signed with [key]. ECDSA P-256: Android
         * knows the Ed25519 of the TV shell only from 13 on.
         */
        fun of(text: String, key: String): DrmRelease? = runCatching {
            val signed = JSONObject(text)
            val payload = signed.getString("payload")
            val public = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes(key)))
            val check = Signature.getInstance("SHA256withECDSA")
            check.initVerify(public)
            check.update(payload.toByteArray())
            if (!check.verify(bytes(signed.getString("sig")))) return null
            read(JSONObject(payload))
        }.getOrNull()

        private fun bytes(base64: String): ByteArray = base64.decodeBase64()!!.toByteArray()

        private fun read(o: JSONObject): DrmRelease? {
            if (o.getString("what") != WHAT) return null
            val bridge = o.getJSONObject("bridge")
            val js = o.getJSONObject("files").getJSONObject(JS)
            return DrmRelease(
                o.getInt("page"), bridge.getInt("min"), bridge.getInt("max"), js.getInt("size"), js.getString("sha256"),
            ).takeIf { it.size in 1..SIZE_MAX }
        }
    }
}

/** The page from the site as it is kept on this TV, in a folder of the app's own. */
internal class DrmStore(private val dir: File) {
    private val state = File(dir, "state.json")
    private var kept: DrmRelease? = null

    /** The highest page ever kept here: a lower one is never taken, nor the same one again after it failed. */
    private var top = 0

    /** When the site was last asked. */
    var asked = 0L
        private set

    init {
        runCatching {
            if (state.exists()) read(JSONObject(state.readText()))
        }
    }

    /** The page to open instead of the app's own, if there is a newer one that still fits this app. */
    @Synchronized
    fun choose(): DrmRelease? {
        val r = kept ?: return null
        val good = r.page > DRM_PAGE && r.fits() && file(r).exists()
        if (good) dir.listFiles()?.forEach { if (it != state && it != file(r)) it.delete() } else reject(r)
        return r.takeIf { good }
    }

    @Synchronized
    fun wants(r: DrmRelease): Boolean = r.fits() && r.page > maxOf(top, DRM_PAGE)

    /** Keeps a page for the next opening. It is written whole before anything points at it. */
    fun keep(r: DrmRelease, bytes: ByteArray) {
        if (!r.whole(bytes)) return
        write(file(r), bytes)
        synchronized(this) {
            if (!wants(r)) return
            kept = r
            top = r.page
            save()
        }
    }

    /** The page did not work here: never again. */
    @Synchronized
    fun reject(r: DrmRelease) {
        if (kept?.page != r.page) return
        kept = null
        save()
        file(r).delete()
    }

    @Synchronized
    fun askedAt(time: Long) {
        asked = time
        save()
    }

    /** The script, or null when it is not what was signed. */
    fun script(r: DrmRelease): ByteArray? = runCatching { file(r).readBytes() }.getOrNull()?.takeIf(r::whole)

    private fun file(r: DrmRelease) = File(dir, "${r.page}.js")

    private fun read(o: JSONObject) {
        top = o.getInt("top")
        asked = o.getLong("asked")
        val r = o.optJSONObject("kept") ?: return
        kept = DrmRelease(r.getInt("page"), r.getInt("min"), r.getInt("max"), r.getInt("size"), r.getString("sha256"))
    }

    private fun save() {
        val r = kept?.let {
            JSONObject().put("page", it.page).put("min", it.bridgeMin).put("max", it.bridgeMax)
                .put("size", it.size).put("sha256", it.sha256)
        }
        val text = JSONObject().put("top", top).put("asked", asked).put("kept", r).toString()
        runCatching { write(state, text.toByteArray()) }
    }

    private fun write(to: File, bytes: ByteArray) {
        dir.mkdirs()
        val part = File(dir, "${to.name}.part")
        try {
            FileOutputStream(part).use {
                it.write(bytes)
                it.fd.sync()
            }
            check(part.renameTo(to))
        } finally {
            // On a full TV half a file must not take the last of the room.
            part.delete()
        }
    }
}

/** Looks for a newer page once a day. [get]: a file of the site, null when there is none; no answer throws. */
internal class DrmUpdate(
    private val store: DrmStore,
    private val key: String,
    private val get: (name: String, max: Int) -> ByteArray?,
) {
    /** The number of the page that waits for the next opening, or null when nothing changed. */
    fun look(now: Long): Int? {
        // A clock set back must not put the next look off for years.
        if (key.isEmpty() || now - store.asked in 0 until DAY_MS) return null
        val r = get("page.json", MANIFEST_MAX)?.let { DrmRelease.of(String(it), key) }?.takeIf(store::wants)
        val bytes = r?.let { get("${it.page}/$JS", it.size) }?.takeIf(r::whole)
        // Only now: a connection that broke is tried again soon, an answer of any kind is enough for the day.
        store.askedAt(now)
        if (r != null && bytes != null) store.keep(r, bytes)
        return r?.page?.takeIf { bytes != null }
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60_000L
        const val MANIFEST_MAX = 8_192
    }
}
