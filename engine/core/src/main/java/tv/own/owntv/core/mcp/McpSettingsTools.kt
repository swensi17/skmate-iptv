package tv.own.owntv.core.mcp

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Every setting the app keeps in its settings file, listed and changed by key name. The keys are found in
 * [SettingsRepository.Keys] itself, so a setting added to the app is here without a second list to keep. Secrets
 * (PIN, passwords, tokens, API keys), the parental lock and the network route are never shown or written. Each change is
 * kept so [revert] can put it back.
 */
internal class McpSettingsTools(private val settings: SettingsRepository, context: Context) {
    private val undo = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private enum class Kind(val label: String) {
        BOOLEAN("boolean"), INT("int"), LONG("long"), FLOAT("float"), DOUBLE("double"), STRING("string"), STRING_SET("string_list"),
    }

    private class Entry(val key: Preferences.Key<*>, val kindByType: Kind?, val writable: Boolean) {
        val name: String get() = key.name
    }

    private val entries: Map<String, Entry> by lazy { discover() }

    private fun discover(): Map<String, Entry> {
        val found = HashMap<String, Entry>()
        val skip = SettingsRepository.Keys.POSITIONS.map { it.name }.toSet()
        for (field in SettingsRepository.Keys::class.java.declaredFields) {
            if (!Preferences.Key::class.java.isAssignableFrom(field.type)) continue
            val key = runCatching {
                field.isAccessible = true
                field.get(SettingsRepository.Keys) as? Preferences.Key<*>
            }.getOrNull() ?: continue
            if (key.name in skip || secret(key.name)) continue
            found[key.name] = Entry(key, kindOfSignature(field.genericType.toString()), key.name !in READ_ONLY && !networkKey(key.name))
        }
        return found.toSortedMap()
    }

    suspend fun list(args: JSONObject): JSONObject {
        val snapshot = settings.rawSnapshot()
        val needle = args.optString("search").lowercase()
        val onlySet = args.optBoolean("only_set", false)
        val offset = args.optInt("offset", 0).coerceAtLeast(0)
        val limit = args.optInt("limit", DEFAULT_PAGE).coerceIn(1, MAX_PAGE)
        val all = entries.values.filter { needle.isEmpty() || needle in it.name }
            .filter { !onlySet || snapshot.contains(valueKey(it)) }
        val out = JSONArray()
        all.drop(offset).take(limit).forEach { out.put(describe(it, snapshot)) }
        return JSONObject().put("total", all.size).put("offset", offset).put("settings", out)
            .put("note", "a key without value follows the app default; theme keys are easier through apply_theme")
    }

    suspend fun get(args: JSONObject): JSONObject {
        val entry = entry(args) ?: return unknown(args)
        return JSONObject().put("setting", describe(entry, settings.rawSnapshot(), longText = true))
    }

    suspend fun set(args: JSONObject): JSONObject {
        val entry = entry(args) ?: return unknown(args)
        if (!entry.writable) return err("this setting can only be changed on the TV itself: ${entry.name}")
        if (!args.has("value")) return err("pass value")
        val snapshot = settings.rawSnapshot()
        val kind = kindOf(entry, snapshot) ?: return err("type of ${entry.name} is not known yet: change it once on the TV")
        val value = convert(kind, args.opt("value"), entry.name) ?: return err(wrong(kind, entry.name))
        remember(entry, snapshot, kind)
        write(entry, value)
        return JSONObject().put("setting", describe(entry, settings.rawSnapshot())).put("canRevert", true)
    }

    suspend fun reset(args: JSONObject): JSONObject {
        val entry = entry(args) ?: return unknown(args)
        if (!entry.writable) return err("this setting can only be changed on the TV itself: ${entry.name}")
        val snapshot = settings.rawSnapshot()
        val kind = kindOf(entry, snapshot) ?: return JSONObject().put("setting", describe(entry, snapshot))
        remember(entry, snapshot, kind)
        settings.rawEdit { it.remove(entry.key) }
        return JSONObject().put("setting", describe(entry, settings.rawSnapshot())).put("canRevert", true)
    }

    /** Puts back the last [steps] changes made through [set] or [reset]. */
    suspend fun revert(args: JSONObject): JSONObject {
        val steps = args.optInt("steps", 1).coerceIn(1, MAX_UNDO)
        val stack = stack()
        if (stack.length() == 0) return err("nothing to revert")
        val restored = JSONArray()
        repeat(steps.coerceAtMost(stack.length())) {
            val last = stack.length() - 1
            val item = stack.getJSONObject(last)
            stack.remove(last)
            val entry = entries[item.optString("key")] ?: return@repeat
            val kind = Kind.entries.firstOrNull { it.label == item.optString("kind") } ?: return@repeat
            if (item.isNull("old")) {
                settings.rawEdit { it.remove(entry.key) }
            } else {
                convert(kind, item.get("old"), entry.name)?.let { write(entry, it) }
            }
            restored.put(entry.name)
        }
        undo.edit().putString(KEY_STACK, stack.toString()).apply()
        return JSONObject().put("restored", restored).put("canRevert", stack.length() > 0)
    }

    fun canRevert(): Boolean = stack().length() > 0

    private fun entry(args: JSONObject): Entry? = entries[args.optString("key")]

    private fun unknown(args: JSONObject) = err("unknown setting: ${args.optString("key").take(MAX_NAME)}; use list_settings")

    private fun err(message: String) = JSONObject().put("error", message)

    private fun describe(entry: Entry, snapshot: Preferences, longText: Boolean = false): JSONObject {
        val out = JSONObject().put("key", entry.name)
        val kind = kindOf(entry, snapshot)
        out.put("type", kind?.label ?: "unknown")
        if (!entry.writable) out.put("readOnly", true)
        val raw = snapshot[valueKey(entry)]
        if (raw != null) out.put("value", toJson(raw, longText))
        return out
    }

    private fun toJson(raw: Any, longText: Boolean): Any = when (raw) {
        is Set<*> -> JSONArray(raw.map { it.toString() }.sorted().take(MAX_SET))
        is String -> if (longText || raw.length <= MAX_TEXT) raw else raw.take(MAX_TEXT) + "…"
        else -> raw
    }

    @Suppress("UNCHECKED_CAST")
    private fun valueKey(entry: Entry): Preferences.Key<Any> = entry.key as Preferences.Key<Any>

    /** The type the stored value has now; failing that, the one the key was declared with. */
    private fun kindOf(entry: Entry, snapshot: Preferences): Kind? = when (snapshot[valueKey(entry)]) {
        null -> entry.kindByType
        is Boolean -> Kind.BOOLEAN
        is Int -> Kind.INT
        is Long -> Kind.LONG
        is Float -> Kind.FLOAT
        is Double -> Kind.DOUBLE
        is String -> Kind.STRING
        is Set<*> -> Kind.STRING_SET
        else -> null
    }

    private fun kindOfSignature(signature: String): Kind? = when {
        "Set" in signature -> Kind.STRING_SET
        "String" in signature -> Kind.STRING
        "Boolean" in signature -> Kind.BOOLEAN
        "Integer" in signature -> Kind.INT
        "Long" in signature -> Kind.LONG
        "Float" in signature -> Kind.FLOAT
        "Double" in signature -> Kind.DOUBLE
        else -> null
    }

    /** A value of exactly [kind], or null when [raw] is not one (or is out of the sensible range). */
    private fun convert(kind: Kind, raw: Any?, name: String): Any? {
        val percent = percentKey(name)
        return when (kind) {
            Kind.BOOLEAN -> raw as? Boolean
            Kind.INT -> whole(raw, percent)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            Kind.LONG -> whole(raw, percent)
            Kind.FLOAT -> (raw as? Number)?.toFloat()?.takeIf { it.isFinite() }
            Kind.DOUBLE -> (raw as? Number)?.toDouble()?.takeIf { it.isFinite() }
            Kind.STRING -> (raw as? String)?.takeIf { it.length <= MAX_VALUE_CHARS }
            Kind.STRING_SET -> stringSet(raw)
        }
    }

    private fun wrong(kind: Kind, name: String): String =
        if (kind == Kind.INT || kind == Kind.LONG) "value must be a whole number${if (percentKey(name)) " from 0 to $MAX_PERCENT" else ""}" else "value must be ${kind.label}"

    private fun percentKey(name: String) = name.endsWith("_pct") || name.endsWith("_percent")

    private fun whole(raw: Any?, percent: Boolean): Long? {
        val n = raw as? Number ?: return null
        val v = n.toLong()
        if (v.toDouble() != n.toDouble()) return null
        return v.takeIf { !percent || it in 0..MAX_PERCENT }
    }

    private fun stringSet(raw: Any?): Set<String>? {
        val array = raw as? JSONArray ?: return null
        if (array.length() > MAX_SET) return null
        val out = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            val s = array.opt(i) as? String ?: return null
            if (s.length > MAX_VALUE_CHARS) return null
            out.add(s)
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun write(entry: Entry, value: Any) {
        settings.rawEdit { it[entry.key as Preferences.Key<Any>] = value }
    }

    private fun remember(entry: Entry, snapshot: Preferences, kind: Kind) {
        val old = snapshot[valueKey(entry)]
        val item = JSONObject().put("key", entry.name).put("kind", kind.label)
            .put("old", if (old == null) JSONObject.NULL else toJson(old, longText = true))
        val stack = stack()
        stack.put(item)
        val trimmed = JSONArray()
        for (i in maxOf(0, stack.length() - MAX_UNDO) until stack.length()) trimmed.put(stack.get(i))
        undo.edit().putString(KEY_STACK, trimmed.toString()).apply()
    }

    private fun stack(): JSONArray = runCatching { JSONArray(undo.getString(KEY_STACK, "[]")) }.getOrDefault(JSONArray())

    private companion object {
        const val PREFS = "mcp_settings_undo"
        const val KEY_STACK = "stack"
        const val DEFAULT_PAGE = 100
        const val MAX_PAGE = 150
        const val MAX_UNDO = 30
        const val MAX_TEXT = 120
        const val MAX_SET = 200
        const val MAX_NAME = 40
        const val MAX_VALUE_CHARS = 4000
        const val MAX_PERCENT = 1000L

        /** Names that hold a secret or a login, or are bookkeeping that must not be touched from outside. */
        val SECRET = Regex(
            "(^|_)(pin|hash|token|password|pass|secret|credential|user|key)(_|$)|api_key|migrat|_checked$|_reset_|_prompted$|" +
                "_applied$|moved_from|^restore_in_progress$|^terms_accepted|^last_backup|^recent_searches$|^guide_auto_matches$|" +
                "^guide_links_|^measured_stream_stats$|festive",
        )

        /** Shown, but changed only on the TV: the parental lock, which profile is active, where files go. */
        val READ_ONLY = setOf("adult_lock", "active_profile_id", "download_root")

        fun secret(name: String): Boolean = SECRET.containsMatchIn(name)

        /** Proxy, DNS and server addresses decide where the app's traffic goes, so they stay with the user. */
        fun networkKey(name: String): Boolean =
            name.startsWith("proxy_") || name.startsWith("dns_") || name.endsWith("_server_url")
    }
}
