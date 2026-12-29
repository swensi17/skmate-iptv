package tv.own.owntv.player

import java.util.Locale
import tv.own.owntv.core.player.TrackLanguages

/** Matches ISO-639-1/2 and regional tags (for example eng, en, and en-US). */
internal fun subtitleLanguageMatches(preferred: String, actual: String?): Boolean {
    if (preferred.isBlank() || actual.isNullOrBlank()) return false
    return languageIdentity(preferred) == languageIdentity(actual)
}

/**
 * ISO 639-2/B ("bibliographic") codes and their 639-2/T equivalents. Broadcast and Matroska tracks
 * often carry the B form (`ger`, `fre`), which [Locale] does not know, so `ger` never matched `de`.
 */
private val BIBLIOGRAPHIC_TO_TERMINOLOGY = mapOf(
    "alb" to "sqi", "arm" to "hye", "baq" to "eus", "bur" to "mya", "chi" to "zho", "cze" to "ces",
    "dut" to "nld", "fre" to "fra", "geo" to "kat", "ger" to "deu", "gre" to "ell", "ice" to "isl",
    "mac" to "mkd", "mao" to "mri", "may" to "msa", "per" to "fas", "rum" to "ron", "slo" to "slk",
    "tib" to "bod", "wel" to "cym",
)

private fun languageIdentity(code: String): String {
    val raw = code.trim().replace('_', '-').lowercase(Locale.ROOT)
    val normalized = BIBLIOGRAPHIC_TO_TERMINOLOGY[raw.substringBefore('-')]
        ?.let { it + raw.removePrefix(raw.substringBefore('-')) } ?: raw
    val locale = Locale.forLanguageTag(normalized)
    return runCatching { locale.isO3Language.lowercase(Locale.ROOT) }
        .getOrNull()
        .takeUnless { it.isNullOrBlank() }
        ?: normalized.substringBefore('-')
}

/**
 * The language a film or a channel is heard in while the viewer has not picked a track: the one from the settings,
 * else the app's own. Blank for "original language": that one is the title's, not a preference of the engine.
 */
internal fun audioPreference(chosen: String, app: Locale = Locale.getDefault()): String = when {
    chosen.isNotBlank() -> TrackLanguages.forEngine(chosen)
    // The app's Norwegian is Bokmal, tracks say plain Norwegian.
    else -> languageIdentity(app.language).let { if (it == "nob" || it == "nno") "nor" else it }
}

/**
 * Whether [title] names the language [code] in words, for a track with no language of its own: "Track 2 - [Russian]",
 * "Русская озвучка". Asked in the language itself, in English and in the app's.
 */
internal fun titleNames(title: String, code: String, app: Locale = Locale.getDefault()): Boolean {
    val identity = languageIdentity(code).ifBlank { return false }
    val language = Locale.forLanguageTag(TrackLanguages.twoLetter(identity) ?: identity)
    // Endings differ ("русский", "русская"): the start of the word is enough.
    val stems = listOf(language, Locale.ENGLISH, app)
        .map { language.getDisplayLanguage(it).lowercase(Locale.ROOT) }
        .filter { it.length > SHORT_CODE }
        .map { it.take(maxOf(STEM_LEAST, it.length - ENDING)) }
    val words = title.lowercase(Locale.ROOT).split(NOT_LETTERS)
    return words.any { word -> word == identity || BIBLIOGRAPHIC_TO_TERMINOLOGY[word] == identity || stems.any(word::startsWith) }
}

/** The name of the language a track carries, by any of the codes streams use; null when it carries none. */
fun trackLanguageName(code: String?, display: Locale): String? = code
    ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
    ?.let { TrackLanguages.displayName(languageIdentity(it), display) }

private const val SHORT_CODE = 3
private const val STEM_LEAST = 5
private const val ENDING = 2
private val NOT_LETTERS = Regex("[^\\p{L}]+")

/**
 * An mpv `alang` / `slang` value for one preferred language: every spelling a track may carry, since
 * mpv compares the text. "deu" → "deu,ger,de". Blank stays blank (no preference).
 */
internal fun mpvLanguageList(code: String): String {
    val t = code.trim().lowercase(Locale.ROOT)
    if (t.isEmpty()) return ""
    val b = BIBLIOGRAPHIC_TO_TERMINOLOGY.entries.firstOrNull { it.value == t }?.key
    return listOfNotNull(t, b, TrackLanguages.twoLetter(t)).distinct().joinToString(",")
}
