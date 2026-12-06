package tv.own.owntv.core.player

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/**
 * Which installed player gets the stream when playback goes outside the app. By default the system asks
 * every time; a chosen player is opened straight away. The choice is a package name kept in preferences.
 */
object ExternalPlayerChoice {
    data class Player(val packageName: String, val label: String)

    /** Installed apps that take a video address and are not browsers, by name. */
    fun installed(context: Context): List<Player> {
        val pm = context.packageManager
        val browsers = browsers(context)
        val found = LinkedHashMap<String, Player>()
        for (mime in PROBE_TYPES) {
            val probe = Intent(Intent.ACTION_VIEW).setDataAndType(PROBE_URL.toUri(), mime)
            for (info in pm.queryIntentActivities(probe, 0)) {
                val pkg = info.activityInfo.packageName
                if (pkg == context.packageName || pkg in browsers || pkg in found) continue
                found[pkg] = Player(pkg, info.loadLabel(pm).toString())
            }
        }
        return found.values.sortedBy { it.label.lowercase() }
    }

    /** The chosen package, or null when the system should ask. */
    fun chosen(context: Context): String? =
        prefs(context).getString(KEY, null)?.takeIf { it.isNotBlank() }

    fun choose(context: Context, packageName: String?) {
        prefs(context).edit().apply { if (packageName == null) remove(KEY) else putString(KEY, packageName) }.apply()
    }

    /** Apps that open ordinary web pages: browsers, which are never offered a stream. */
    internal fun browsers(context: Context): Set<String> {
        val page = Intent(Intent.ACTION_VIEW, "https://example.com/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        return context.packageManager.queryIntentActivities(page, 0).map { it.activityInfo.packageName }.toSet()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private const val FILE = "external_player"
    private const val KEY = "package"
    private const val PROBE_URL = "https://example.com/video"
    private val PROBE_TYPES = listOf("video/*", "video/mp4", "video/mp2t", "application/x-mpegURL")
}
