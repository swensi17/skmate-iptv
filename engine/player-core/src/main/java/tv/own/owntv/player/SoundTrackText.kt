package tv.own.owntv.player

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
