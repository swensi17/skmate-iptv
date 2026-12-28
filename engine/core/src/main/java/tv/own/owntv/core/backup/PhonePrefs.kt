package tv.own.owntv.core.backup

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * How the phone interface is set up (gestures, tags and the like), as a backup carries it. Each page of it keeps a
 * file of its own; a new one only has to be named in [FILES]. What reads a file listens to it, or reads it at the
 * next start.
 */
class PhonePrefs(private val context: Context) {
    private fun file(name: String): SharedPreferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun export(): JSONObject = JSONObject().apply {
        FILES.forEach { name -> file(name).all.takeIf { it.isNotEmpty() }?.let { put(name, encodePrefs(it)) } }
    }

    /** Puts back only the files named here, whatever [from] holds; what it says nothing about stays. */
    fun import(from: JSONObject) = FILES.forEach { name ->
        val stored = from.optJSONObject(name) ?: return@forEach
        val edit = file(name).edit()
        decodePrefs(stored).forEach { (key, value) ->
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        edit.apply()
    }

    companion object {
        val FILES = listOf("phone_gestures", "tablet_view", "phone_tags", "phone_bar", "phone_touch", "phone_recordings", "phone_lists", "phone_player")
    }
}

/** Each value goes with its type: read back as another one it would throw at the page that asks for it. */
internal fun encodePrefs(values: Map<String, *>): JSONObject = JSONObject().apply {
    values.forEach { (key, value) ->
        val type = when (value) {
            is Boolean -> "b"
            is Int -> "i"
            is Long -> "l"
            is Float -> "f"
            is String -> "s"
            is Set<*> -> "a"
            else -> return@forEach
        }
        put(key, JSONObject().put("t", type).put("v", if (value is Set<*>) JSONArray(value.toList()) else value.toString()))
    }
}

internal fun decodePrefs(from: JSONObject): Map<String, Any> = buildMap {
    from.keys().forEach { key ->
        val entry = from.optJSONObject(key) ?: return@forEach
        val text = entry.optString("v")
        val value: Any? = when (entry.optString("t")) {
            "b" -> text.toBooleanStrictOrNull()
            "i" -> text.toIntOrNull()
            "l" -> text.toLongOrNull()
            "f" -> text.toFloatOrNull()
            "s" -> text
            "a" -> entry.optJSONArray("v")?.let { all -> (0 until all.length()).mapTo(LinkedHashSet()) { all.getString(it) } }
            else -> null
        }
        if (value != null) put(key, value)
    }
}
