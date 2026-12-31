package tv.own.owntv.ui.theme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.runBlocking
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.uispec.UiSpecStore

/**
 * After crashes right at the start ([EarlyCrashes]) the app opens in its usual look: a frame, a font or a background
 * that cannot be drawn would close it again before the viewer reaches the settings. What was chosen is kept in [KEPT].
 */
internal object LookReset {
    /** The small files of the look beside the settings, each with the usual value of what it stores. */
    private val files: Map<String, Map<String, Any>> = mapOf(
        DevicePerf.FILE to mapOf(DevicePerf.KEY_LOOK to DevicePerf.Look.AUTO.name),
        MotionPrefs.FILE to MotionPrefs.usual,
        ChannelViewPrefs.FILE to ChannelViewPrefs.usual,
    )

    /** To be called before anything of the look is read. True when something was put back. */
    fun afterCrashes(context: Context, settings: SettingsRepository, layout: UiSpecStore): Boolean {
        if (!EarlyCrashes.takeRepeated(context)) return false
        val kept = context.getSharedPreferences(KEPT, Context.MODE_PRIVATE)
        var isChanged = putFilesBack(context, kept)
        // The first frame waits for it: drawn with the old values it would close the app once more.
        runCatching {
            runBlocking {
                settings.putUsualLookBack { chosen ->
                    keep(kept, SETTINGS, chosen)
                    isChanged = isChanged || chosen.isNotEmpty()
                }
            }
        }
        // The store keeps the layout before this one by itself.
        if (!layout.isStandard()) {
            layout.reset()
            isChanged = true
        }
        return isChanged
    }

    private fun putFilesBack(context: Context, kept: SharedPreferences): Boolean {
        var isChanged = false
        for ((file, usual) in files) {
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val chosen = prefs.all.filter { (key, value) -> key in usual && value != null && value != usual[key] }
                .mapValues { (_, value) -> value as Any }
            if (chosen.isEmpty()) continue
            keep(kept, file, chosen)
            prefs.edit().apply { chosen.keys.forEach(::remove) }.commit()
            isChanged = true
        }
        if (isChanged) DevicePerf.init(context)
        return isChanged
    }

    /** On the disk before the choice goes, so a start cut short here loses nothing. */
    private fun keep(kept: SharedPreferences, file: String, chosen: Map<String, Any>) {
        val edit = kept.edit()
        for ((key, value) in chosen) {
            val name = "$file/$key"
            when (value) {
                is Int -> edit.putInt(name, value)
                is Long -> edit.putLong(name, value)
                is Float -> edit.putFloat(name, value)
                is Boolean -> edit.putBoolean(name, value)
                else -> edit.putString(name, value.toString())
            }
        }
        edit.commit()
    }

    const val KEPT = "look_before"
    const val SETTINGS = "settings"
}
