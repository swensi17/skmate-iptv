package tv.own.owntv.core.update

import org.json.JSONObject
import java.io.File

/**
 * What the last look for an update found, kept so that the looks the app makes by itself ask GitHub once in [KEEP_MS]
 * and not at every start: a home that shares its address with others would use up their questions too.
 */
internal class UpdateAnswer(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    /** [info] null: GitHub answered and refused, so there is nothing to show and no reason to ask again yet. */
    class Kept(val info: UpdateManager.UpdateInfo?)

    fun keep(info: UpdateManager.UpdateInfo?) {
        val o = JSONObject().put("at", now())
        info?.let { o.put("version", it.version).put("notes", it.notes).put("url", it.apkUrl).put("sum", it.sha256) }
        runCatching { file.writeText(o.toString()) }
    }

    /** The answer while it is fresh. A clock set back does not keep it for years. */
    fun fresh(): Kept? = runCatching {
        val o = JSONObject(file.readText())
        val version = o.optString("version")
        val sum = o.optString("sum").ifEmpty { null }
        val info = UpdateManager.UpdateInfo(version, o.optString("notes"), o.optString("url"), sum)
        Kept(info.takeIf { version.isNotEmpty() }).takeIf { now() - o.getLong("at") in 0 until KEEP_MS }
    }.getOrNull()

    companion object {
        /** Below the shortest "every N hours" of the settings (6), so a look that is due then does ask. */
        const val KEEP_MS = 3 * 3_600_000L
    }
}
