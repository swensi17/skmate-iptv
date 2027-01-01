package tv.own.owntv.core.update

import java.io.File
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

/** What the next press of Install does. */
internal enum class InstallWay {
    /** The system's own page with the "unknown apps" switch of this app. */
    SETTINGS,

    /** The system installer's window. */
    INSTALLER,

    /** An install session: its refusal comes back with a reason, which the window's never does. */
    SESSION,
}

/**
 * How far putting one version in has come. It is kept on disk: Android 11 and newer close the app the moment its
 * "unknown apps" switch is turned on, and what was only in memory was forgotten, so the update began anew.
 */
internal data class InstallAttempt(
    val version: String,
    /** The settings were opened once. They are not opened again in this attempt, whatever the system says of the switch. */
    val sentToSettings: Boolean = false,
    /** The viewer is in those settings now: the install goes on as soon as the app is back. */
    val waiting: Boolean = false,
    /** The installer's window was opened and the version is still not in. */
    val windowShown: Boolean = false,
    val at: Long = 0L,
) {
    /**
     * [allowed]: what the system says of the switch. Some TVs say no to an app that is switched on, so after the one
     * visit to the settings its answer stops nothing: the installer asks the system itself.
     */
    fun next(allowed: Boolean): InstallWay = when {
        !allowed && !sentToSettings -> InstallWay.SETTINGS
        !allowed || windowShown -> InstallWay.SESSION
        else -> InstallWay.INSTALLER
    }

    fun after(way: InstallWay, now: Long): InstallAttempt = when (way) {
        InstallWay.SETTINGS -> copy(sentToSettings = true, waiting = true, at = now)
        // The window and the session in turn: where one of them does not get through, the next press takes the other.
        InstallWay.INSTALLER -> copy(waiting = false, windowShown = true, at = now)
        InstallWay.SESSION -> copy(waiting = false, windowShown = false, at = now)
    }

    /** Whether the viewer may still be on the way back from the settings; much later the app opens as always. */
    fun isWaitingAt(now: Long): Boolean = waiting && now - at in 0..WAIT_MS

    private companion object {
        const val WAIT_MS = 15L * 60 * 1000
    }
}

/** Keeps the one [InstallAttempt] in [file], with the update it is about, so that a new run of the app goes on. */
internal class InstallAttempts(private val file: File) {
    /** The same as in the file, for a TV with no room to write it: the viewer must not be sent round for ever. */
    @Volatile private var last: Pair<InstallAttempt, UpdateManager.UpdateInfo>? = null

    fun of(version: String): InstallAttempt = read()?.first?.takeIf { it.version == version } ?: InstallAttempt(version)

    /** The attempt whose viewer went to the settings, and its update. */
    fun waiting(now: Long): UpdateManager.UpdateInfo? = read()?.takeIf { it.first.isWaitingAt(now) }?.second

    fun keep(attempt: InstallAttempt, info: UpdateManager.UpdateInfo) {
        last = attempt to info
        val json = JSONObject()
            .put("version", info.version).put("notes", info.notes).put("url", info.apkUrl).put("sha256", info.sha256)
            .put("settings", attempt.sentToSettings).put("waiting", attempt.waiting)
            .put("window", attempt.windowShown).put("at", attempt.at)
        try {
            file.writeText(json.toString())
        } catch (_: IOException) {
            // This run of the app still goes on, only a new one would ask once more.
        }
    }

    fun forget() {
        last = null
        file.delete()
    }

    private fun read(): Pair<InstallAttempt, UpdateManager.UpdateInfo>? = last ?: stored()

    private fun stored(): Pair<InstallAttempt, UpdateManager.UpdateInfo>? = try {
        val o = JSONObject(file.readText())
        val version = o.getString("version")
        val attempt = InstallAttempt(
            version, o.getBoolean("settings"), o.getBoolean("waiting"), o.getBoolean("window"), o.getLong("at"),
        )
        attempt to UpdateManager.UpdateInfo(
            version, o.getString("notes"), o.getString("url"), o.optString("sha256").ifEmpty { null },
        )
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }
}
