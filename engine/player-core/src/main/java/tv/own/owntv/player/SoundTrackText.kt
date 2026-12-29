package tv.own.owntv.player

import java.util.Locale

/** Words for a list of sound tracks: two of one language, or of none, still read as two different ones. */
object SoundTrackText {
    private const val SEPARATOR = " · "

    /** The start of a codec's name, as either engine spells it, and the name viewers know. The first match wins. */
    private val CODECS = listOf(
        "eac3-joc" to "Dolby Atmos",
        "eac3" to "Dolby Digital+", "e-ac3" to "Dolby Digital+", "ec-3" to "Dolby Digital+", "a/52 b" to "Dolby Digital+",
        "ac3" to "Dolby Digital", "ac-3" to "Dolby Digital", "a52" to "Dolby Digital", "a/52" to "Dolby Digital",
        "ac4" to "Dolby AC-4", "true-hd" to "Dolby TrueHD", "truehd" to "Dolby TrueHD", "mlp" to "Dolby TrueHD",
        "vnd.dts" to "DTS", "dts" to "DTS",
        "mp4a" to "AAC", "aac" to "AAC", "mpeg aac" to "AAC",
        "mpeg" to "MPEG", "mpga" to "MPEG", "mp2" to "MPEG", "mp3" to "MP3",
        "opus" to "Opus", "flac" to "FLAC", "vorbis" to "Vorbis",
    )

    /** "5.1 · Dolby Digital", or as much of it as the stream says. */
    fun detail(codec: String?, channels: Int?): String? = listOfNotNull(
        channels?.takeIf { it > 0 }?.let(LivePreviewEngine::channelsLabel),
        codecName(codec),
    ).joinToString(SEPARATOR).ifEmpty { null }

    internal fun codecName(codec: String?): String? {
        val c = codec?.lowercase()?.removePrefix("audio/")?.trim()?.ifEmpty { null } ?: return null
        return CODECS.firstOrNull { c.startsWith(it.first) }?.second
    }

    /** What a described or commented sound calls itself, in the names streams carry. */
    private val COMMENTARY = Regex(
        "тифло|комментар|незряч|слабовидящ|commentar|kommentar|descripti|described|visual(ly)? impaired|\\baudio desc|\\bad\\b",
        RegexOption.IGNORE_CASE,
    )

    /** The codes broadcasters give such a sound in place of a language. */
    private val COMMENTARY_CODES = setOf("qad", "nar")

    internal fun isCommentary(label: String, code: String?): Boolean =
        code?.lowercase() in COMMENTARY_CODES || COMMENTARY.containsMatchIn(label)

    /** libVLC's way of naming: "Track 2 - [Russian]", "Dubbing - [Russian]", "Track 2". */
    private val VLC_LANGUAGE = Regex("\\s*-\\s*\\[[^\\]]+\\]$")
    private val VLC_NUMBER = Regex("Track \\d+")
    private val COUNTER = Regex("\\s*\\d+$")

    /**
     * What a track is called in the menu: its language and, after it, the stream's own name ("Русский · Дубляж"). A name
     * that already says the language stays alone. Null when the stream says neither.
     */
    fun shown(label: String, code: String?, display: Locale): String? {
        val language = trackLanguageName(code, display)
        val own = label.trim().let { if (language == null) it else it.replace(VLC_LANGUAGE, "") }
            .takeUnless { it.isEmpty() || VLC_NUMBER.matches(it) }
        if (own == null || language == null) return own ?: language
        val word = own.replace(COUNTER, "")
        val spellings = listOf(display, Locale.ENGLISH, Locale.getDefault(), Locale.forLanguageTag(code.orEmpty()))
        return when {
            spellings.any { word.equals(trackLanguageName(code, it), ignoreCase = true) } -> language + own.removePrefix(word)
            titleNames(own, code.orEmpty(), display) -> own
            else -> language + SEPARATOR + own
        }
    }

    /**
     * One name for one track: the second "Russian" becomes "Russian 2", a track with no name its number. The live
     * engine remembers a choice by this name, so two equal ones brought the first back.
     */
    fun distinct(names: List<String?>): List<String> {
        val seen = HashMap<String, Int>()
        return names.mapIndexed { i, raw ->
            val name = raw?.trim()?.ifEmpty { null } ?: "${i + 1}"
            val nth = (seen[name] ?: 0) + 1
            seen[name] = nth
            if (nth == 1) name else "$name $nth"
        }
    }
}
