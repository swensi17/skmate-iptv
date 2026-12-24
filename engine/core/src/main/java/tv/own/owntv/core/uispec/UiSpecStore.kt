package tv.own.owntv.core.uispec

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * The screen layout the user's AI assistant set, kept as a validated JSON spec. The screens read [spec]; an empty spec
 * is the app's standard look. Before a change the old spec is kept, so [revert] (and the Restore button on the TV) can
 * put it back; [reset] goes to the standard look.
 */
class UiSpecStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val state: MutableStateFlow<UiSpec>

    init {
        // A preview that was never applied (the app was closed meanwhile) must not stay: the old layout comes back.
        if (prefs.getBoolean(KEY_PREVIEW, false)) {
            val old = prefs.getString(KEY_PREVIEW_BASE, null)
            val edit = prefs.edit().remove(KEY_PREVIEW).remove(KEY_PREVIEW_BASE)
            if (old != null) edit.putString(KEY_CURRENT, old) else edit.remove(KEY_CURRENT)
            edit.apply()
        }
        state = MutableStateFlow(UiSpecs.parseStored(prefs.getString(KEY_CURRENT, null)))
    }

    val spec: StateFlow<UiSpec> = state.asStateFlow()

    fun currentJson(): JSONObject = runCatching { JSONObject(prefs.getString(KEY_CURRENT, "{}") ?: "{}") }
        .getOrDefault(JSONObject()).also(UiSpecs::renameSections)

    fun hasPrevious(): Boolean = prefs.contains(KEY_PREVIOUS)

    fun isStandard(): Boolean = state.value.isEmpty()

    /** Marks the spec now stored as a preview: it is dropped at the next start unless [keep] is called. */
    fun markPreview(base: JSONObject) {
        if (!prefs.getBoolean(KEY_PREVIEW, false)) prefs.edit().putBoolean(KEY_PREVIEW, true).putString(KEY_PREVIEW_BASE, base.toString()).apply()
    }

    /** The preview became the layout (or ended): nothing is dropped at the next start. */
    fun keep() {
        prefs.edit().remove(KEY_PREVIEW).remove(KEY_PREVIEW_BASE).apply()
    }

    /** Stores [json] as the whole spec. [remember] keeps the old one for [revert]. */
    fun set(json: JSONObject, spec: UiSpec, remember: Boolean = true) {
        val edit = prefs.edit()
        if (remember) edit.putString(KEY_PREVIOUS, currentJson().toString())
        edit.putString(KEY_CURRENT, json.toString()).apply()
        state.value = spec
    }

    /** Back to the standard look; the spec before stays available to [revert]. */
    fun reset() {
        keep()
        set(JSONObject(), UiSpec())
    }

    /** Puts back the spec kept before the last change. False when none is kept. */
    fun revert(): Boolean {
        keep()
        val raw = prefs.getString(KEY_PREVIOUS, null) ?: return false
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        prefs.edit().putString(KEY_CURRENT, raw).remove(KEY_PREVIOUS).apply()
        state.value = UiSpecs.parseStored(json.toString())
        return true
    }

    private fun versions(): JSONObject = runCatching { JSONObject(prefs.getString(KEY_VERSIONS, "{}") ?: "{}") }.getOrDefault(JSONObject())

    /** Names of the saved design versions, oldest first. */
    fun versionNames(): List<String> = versions().keys().asSequence().toList()

    fun version(name: String): JSONObject? = versions().optJSONObject(name)?.also(UiSpecs::renameSections)

    /** Keeps the spec now in use under [name]; false when the store is full (a new name beyond [MAX_VERSIONS]). */
    fun saveVersion(name: String): Boolean {
        val all = versions()
        if (!all.has(name) && all.length() >= MAX_VERSIONS) return false
        all.put(name, currentJson())
        prefs.edit().putString(KEY_VERSIONS, all.toString()).apply()
        return true
    }

    fun deleteVersion(name: String): Boolean {
        val all = versions()
        if (all.remove(name) == null) return false
        prefs.edit().putString(KEY_VERSIONS, all.toString()).apply()
        return true
    }

    companion object {
        const val MAX_VERSIONS = 20
        const val MAX_NAME = 40
        private const val PREFS = "ui_spec"
        private const val KEY_CURRENT = "current"
        private const val KEY_PREVIOUS = "previous"
        private const val KEY_PREVIEW = "preview"
        private const val KEY_PREVIEW_BASE = "preview_base"
        private const val KEY_VERSIONS = "versions"
    }
}
