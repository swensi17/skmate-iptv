package tv.own.owntv.core.parser

/**
 * Guide text as a feed should have sent it. Some providers double-escape their synopses, so the words
 * arrive with a literal backslash-r-backslash-n between them ("England\r\nAt 29-9-2026") and the guide
 * showed the escape codes. Those become real line breaks (a tab a space), runs of spaces collapse, and
 * blank lines at the ends go.
 */
object EpgText {
    private val lineBreaks = Regex("""(\\r\\n|\\n|\\r)+""")
    private val spaces = Regex("""[ \t]{2,}""")

    private val pictographs = Regex("[\\x{2190}-\\x{21FF}\\x{2300}-\\x{23FF}\\x{25A0}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{1F000}-\\x{1FAFF}\\x{FE0F}\\x{200D}]")

    fun clean(text: String?): String? = text
        // Emoji, arrows and pictographs: most TVs have no glyph for them and draw an empty box.
        ?.replace(pictographs, "")
        ?.replace(lineBreaks, "\n")
        ?.replace("\\t", " ")
        ?.replace(spaces, " ")
        ?.lines()?.joinToString("\n") { it.trim() }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}
