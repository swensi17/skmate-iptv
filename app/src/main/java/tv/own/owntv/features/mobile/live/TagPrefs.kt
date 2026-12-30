@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.live

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.parseLiveKey
import tv.own.owntv.core.live.serialize
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.mobile.kit.ChipLook
import tv.own.owntv.features.mobile.kit.ChipSize

/** A colour a tag can be given. Stored as [hex], so a new one can be added and an old one taken out. */
internal enum class TagColor(val hex: String, val label: Int) {
    RED("#E5484D", R.string.tel_color_red),
    ORANGE("#F2762E", R.string.tel_color_orange),
    AMBER("#FFB454", R.string.settings_accent_amber),
    GREEN("#3DAA6D", R.string.settings_accent_green),
    TEAL("#1FA8A0", R.string.settings_accent_teal),
    BLUE("#3E8BFF", R.string.settings_accent_blue),
    VIOLET("#8E7BFF", R.string.settings_accent_violet),
    PINK("#E9559B", R.string.settings_color_pink),
}

private const val HEX = 16
private const val OPAQUE = 0xFF000000
private val HexColor = Regex("#[0-9A-Fa-f]{6}")

/** "#RRGGBB" as a colour, or null for anything else a file may hold. */
internal fun tagColor(hex: String?): Color? = hex?.takeIf(HexColor::matches)?.let { Color(it.drop(1).toLong(HEX) or OPAQUE) }

/** The tags every section has, whatever the playlist. */
internal val LiveKey.isFixed: Boolean get() = this !is LiveKey.Folder && this !is LiveKey.Custom

internal val FixedTags: List<LiveKey> = listOf(LiveKey.Favorites, LiveKey.History, LiveKey.Catchup, LiveKey.All)

/** How the tags over the lists look, and what the viewer did to the ones that are not a playlist's. */
@Immutable
internal data class TagLook(
    val size: ChipSize = ChipSize.NORMAL,
    val round: Boolean = false,
    val filled: Boolean = true,
    /** The colour of the chosen tag, or null for the app's accent. */
    val chosen: String? = null,
    val icons: Boolean = false,
    val order: List<LiveKey> = FixedTags,
    val hidden: Set<LiveKey> = emptySet(),
    val colors: Map<LiveKey, String> = emptyMap(),
) {
    val chip: ChipLook get() = ChipLook(size, round, filled, tagColor(chosen))

    /** The way out of a hidden group leads to all of the section, so that one always stays. */
    fun arrange(items: List<LiveRailItem>): List<LiveRailItem> {
        val (fixed, groups) = items.partition { it.key.isFixed }
        return fixed.filter { it.key == LiveKey.All || it.key !in hidden }.sortedBy { order.indexOf(it.key) } + groups
    }

    fun painted(key: LiveKey, color: String?): TagLook = copy(colors = if (color == null) colors - key else colors + (key to color))

    /** The next of [seen] on the way from [key]; the ones out of sight are passed over. */
    fun beside(key: LiveKey, up: Boolean, seen: List<LiveKey>): LiveKey? {
        val at = order.indexOf(key)
        return (if (up) order.take(at).asReversed() else order.drop(at + 1)).firstOrNull { it in seen }
    }

    fun moved(key: LiveKey, up: Boolean, seen: List<LiveKey> = FixedTags): TagLook {
        val to = beside(key, up, seen)?.let(order::indexOf) ?: return this
        return copy(order = (order - key).toMutableList().apply { add(to, key) })
    }
}

/** [TagLook] on this device; only what differs from the usual is kept. The names are stored: add, never rename. */
internal object TagPrefs {
    private const val FILE = "phone_tags"
    private const val SIZE = "size"

    /** Kept as "no" for round tags; an old "yes" means what is usual now. */
    private const val SOFT = "soft"
    private const val OUTLINE = "outline"
    private const val CHOSEN = "chosen"
    private const val ICONS = "icons"
    private const val ORDER = "order"
    private const val HIDDEN = "hidden"
    private const val COLORS = "colors"
    private var prefs: SharedPreferences? = null

    // A backup put back writes the file behind this object. Held here: the file itself keeps no hold on it.
    private val restored = SharedPreferences.OnSharedPreferenceChangeListener { file, _ -> look = read(file) }

    var look by mutableStateOf(TagLook())
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val file = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        look = read(file)
        file.registerOnSharedPreferenceChangeListener(restored)
    }

    private fun read(file: SharedPreferences): TagLook {
        val order = keys(file.getString(ORDER, null))
        return TagLook(
            size = ChipSize.entries.firstOrNull { it.name == file.getString(SIZE, null) } ?: ChipSize.NORMAL,
            round = !file.getBoolean(SOFT, true), filled = !file.getBoolean(OUTLINE, false),
            chosen = file.getString(CHOSEN, null), icons = file.getBoolean(ICONS, false),
            order = (order + FixedTags).distinct(), hidden = keys(file.getString(HIDDEN, null)).toSet(),
            colors = file.getString(COLORS, null).orEmpty().split(',').mapNotNull { pair ->
                val key = parseLiveKey(pair.substringBefore('=')) ?: return@mapNotNull null
                key to pair.substringAfter('=')
            }.toMap(),
        )
    }

    private fun keys(stored: String?): List<LiveKey> = stored.orEmpty().split(',').mapNotNull(::parseLiveKey).filter { it.isFixed }

    fun set(next: TagLook) {
        look = next
        val usual = TagLook()
        val edit = prefs?.edit()?.clear() ?: return
        if (next.size != usual.size) edit.putString(SIZE, next.size.name)
        if (next.round) edit.putBoolean(SOFT, false)
        if (!next.filled) edit.putBoolean(OUTLINE, true)
        if (next.chosen != null) edit.putString(CHOSEN, next.chosen)
        if (next.icons) edit.putBoolean(ICONS, true)
        if (next.order != usual.order) edit.putString(ORDER, next.order.joinToString(",") { it.serialize() })
        if (next.hidden.isNotEmpty()) edit.putString(HIDDEN, next.hidden.joinToString(",") { it.serialize() })
        if (next.colors.isNotEmpty()) edit.putString(COLORS, next.colors.entries.joinToString(",") { "${it.key.serialize()}=${it.value}" })
        edit.apply()
    }
}

@Composable
internal fun tagLook(): TagLook {
    TagPrefs.init(LocalContext.current)
    return TagPrefs.look
}
