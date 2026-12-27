package tv.own.owntv.features.drm

import android.content.Context
import java.io.File

/**
 * Two starts of the design cut off before it was on the screen, and the app opens in its own look: a system WebView
 * that takes the whole app down with it must not do so on every start.
 */
internal class DrmStart(context: Context) {
    private val prefs = context.getSharedPreferences("drm_design", Context.MODE_PRIVATE)

    /** The design was on this TV before this start: every start of it leaves this file behind. */
    val known: Boolean = File(context.filesDir.parentFile, "shared_prefs/drm_design.xml").exists()

    /**
     * There while a start is on its way. Settings are written a moment later: an app closed right after its page came
     * up was taken for one that died on it. A file goes at once.
     */
    private val going = File(context.noBackupFilesDir, "lite.start")
    private val cuts = if (going.exists()) prefs.getInt(CUT, 0) else 0

    /** The start before this one was cut off. */
    val cut: Boolean = cuts > 0

    /** False when the design is not to be tried again. */
    fun begin(): Boolean {
        if (cuts >= CUT_MAX) { done(); return false }
        // Written at once: what it guards against is the process dying in the next second.
        prefs.edit().putInt(CUT, cuts + 1).commit()
        runCatching { going.createNewFile() }
        return true
    }

    /** The design is up, or was left in the ordinary way. */
    fun done() {
        going.delete()
        prefs.edit().remove(CUT).apply()
    }

    private companion object {
        const val CUT = "cut_starts"
        const val CUT_MAX = 2
    }
}
