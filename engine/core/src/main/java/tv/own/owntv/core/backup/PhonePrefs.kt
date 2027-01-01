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

    /** What is everyone's and what belongs to [profiles]. */
    fun export(profiles: Set<Long>): JSONObject = JSONObject().apply {
        FILES.forEach { name ->
            val kept = file(name).all.filterKeys { key -> ProfilePrefs.profileOf(key).let { it == null || it in profiles } }
            if (kept.isNotEmpty()) put(name, encodePrefs(kept))
        }
    }

    /**
     * Puts back only the files named here, whatever [from] holds; what it says nothing about stays. [profiles]: who
     * each profile of the file is on this device.
     */
    fun import(from: JSONObject, profiles: Map<Long, Long>) = FILES.forEach { name ->
        val stored = decodePrefs(from.optJSONObject(name) ?: return@forEach)
        val edit = file(name).edit()
        ownedBefore(stored, file(name).all.keys).forEach(edit::remove)
        withProfiles(stored, profiles).forEach { (key, value) ->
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

/** The keys of [stored] for the profiles of this device; what belongs to somebody who is not here is left out. */
internal fun withProfiles(stored: Map<String, Any>, profiles: Map<Long, Long>): Map<String, Any> = buildMap {
    stored.forEach { (key, value) ->
        val from = ProfilePrefs.profileOf(key)
        val to = profiles[from]
        if (from == null) put(key, value) else if (to != null) put(ProfilePrefs.keyOf(ProfilePrefs.nameOf(key), to), value)
    }
}

/** A copy made before the profiles had their own speaks for all of them: what they chose since gives way to it. */
internal fun ownedBefore(stored: Map<String, Any>, here: Set<String>): List<String> =
    if (stored.keys.any { ProfilePrefs.profileOf(it) != null }) {
        emptyList()
    } else {
        here.filter { ProfilePrefs.profileOf(it) != null && ProfilePrefs.nameOf(it) in stored }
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
