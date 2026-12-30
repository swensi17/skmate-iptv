package tv.own.owntv.core.kino

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** What a marked part is; [ASK] is one that only its button leaves on the site too, and it goes with the ads. */
enum class SkipKind(internal val word: String) { AD("ad"), INTRO("intro"), RECAP("recap"), ASK("ask") }

/** What the viewer lets be skipped. [word] is how the choice is kept: it never changes. */
enum class SkipMode(val word: String) {
    AUTO("auto"),
    ADS("ads"),
    INTROS("intros"),
    ASK("ask"),
    OFF("off"),
    ;

    /** Whether a part of [kind] may go by itself; null: it is not offered at all. */
    fun takes(kind: SkipKind): Boolean? {
        val isAd = kind == SkipKind.AD || kind == SkipKind.ASK
        return when (this) {
            AUTO -> true
            ADS -> true.takeIf { isAd }
            INTROS -> true.takeIf { !isAd }
            ASK -> false
            OFF -> null
        }
    }

    companion object {
        fun of(word: String?): SkipMode = entries.firstOrNull { it.word == word } ?: AUTO
    }
}

/** A part from one second to another. [isSure]: it may be left without being asked. */
data class SkipPart(val from: Double, val to: Double, val kind: SkipKind, val isSure: Boolean)

/**
 * The ads and the intro of what plays, as viewers marked them. [length] is that of the marked video in seconds, or 0:
 * the marks of a clip of YouTube were made on this very video, an episode of a playlist may be cut otherwise.
 */
class SkipMarks(val length: Double, val parts: List<SkipPart>) {
    /**
     * The part at second [at] of a video [long] seconds long. One that runs to the very end is never sure: leaving it
     * closes the film.
     */
    fun partAt(at: Double, long: Double): SkipPart? {
        val isOther = long <= 0 || (length > 0 && abs(length - long) > SAME)
        val part = if (isOther) null else parts.firstOrNull { at >= it.from - EARLY && at < it.to - LEAST && it.from < long }
        return if (part != null && part.to >= long - SAME) part.copy(to = long, isSure = false) else part
    }

    companion object {
        /** Another cut of the video has its parts somewhere else. */
        private const val SAME = 3.0
        private const val EARLY = 0.3

        /** So little left of a part is not worth a button. */
        private const val LEAST = 2.0

        fun of(text: String): SkipMarks {
            val root = JSONObject(text)
            val length = root.optDouble("d", 0.0)
            val rows = root.optJSONArray("s") ?: JSONArray()
            return SkipMarks(length, (0 until rows.length()).mapNotNull { partOf(rows.optJSONArray(it), length > 0) })
        }

        private fun partOf(row: JSONArray?, isSure: Boolean): SkipPart? {
            val kind = SkipKind.entries.firstOrNull { it.word == row?.optString(2) }
            if (row == null || kind == null) return null
            return SkipPart(row.optDouble(0, 0.0), row.optDouble(1, 0.0), kind, isSure).takeIf { it.to > it.from }
        }
    }
}

/** The names the server knows the marks by; null: nobody marks this. */
object SkipNames {
    private val YouTube = Regex("[\\w-]{11}")

    /** Of a clip by the key its site knows it by: only those of YouTube are marked. */
    fun ofClip(key: String): String? = key.takeIf(YouTube::matches)?.let { "yt-$it" }

    fun ofFilm(tmdb: Int): String = "movie-$tmdb"
    fun ofEpisode(tmdb: Int, season: Int, episode: Int): String = "tv-$tmdb-$season-$episode"

    /** Of a film of the hall by its number there ([playId]): the marks are of a film as a whole, never of its parts. */
    fun ofHall(id: Long, isWhole: Boolean): String? {
        val key = playedOf(id)?.first?.takeIf { isWhole && it.startsWith("m") }
        return key?.drop(1)?.toIntOrNull()?.let(::ofFilm)
    }
}
