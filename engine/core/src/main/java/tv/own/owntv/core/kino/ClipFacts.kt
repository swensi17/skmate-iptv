package tv.own.owntv.core.kino

import org.json.JSONObject

/**
 * What the site of a clip says of it, asked by the server once for everybody. Any of it may be missing: an empty text
 * or a zero then. [cameOut] is its day, "2026-12-29"; [by] whose it is, [channel] the channel of the hall it is of.
 */
class ClipFacts(
    val plot: String,
    val cameOut: String,
    val views: Long,
    val by: String,
    val channel: String,
    val seconds: Int,
) {
    companion object {
        fun of(text: String): ClipFacts = JSONObject(text).run {
            ClipFacts(words("d"), words("a"), optLong("v"), words("by"), words("c"), optInt("s"))
        }

        private fun JSONObject.words(name: String): String = (opt(name) as? String)?.trim().orEmpty()
    }
}

/** The name the server knows a clip by, or a film the author added from any site; null for a film TMDB tells of. */
val KinoItem.siteKey: String? get() = key.takeIf { isClip || (isMine && AddedKey.matches(it)) }

/** The channel [id], or the one [film] is a clip of. */
fun Map<String, KinoTubePages.Had>.tubeOf(tubes: List<KinoTube>, film: KinoItem, id: String): KinoTube? =
    tubes.firstOrNull { tube -> tube.id == id || clipsOf(tube).any { it.key == film.key } }

/** Of the clips [all] of a channel those around [key]: the ones that came out before it, then the newer ones. */
fun clipsAround(all: List<KinoItem>, key: String): List<KinoItem> {
    val at = all.indexOfFirst { it.key == key }
    // A channel may have thousands: they are not copied for the twenty that are shown.
    val before = all.subList(at + 1, all.size).take(AROUND)
    return before + all.subList(0, at.coerceAtLeast(0)).take(AROUND - before.size)
}

private val AddedKey = Regex("x[0-9a-f]{10}")
private const val AROUND = 20
