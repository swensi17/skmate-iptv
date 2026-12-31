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

    /** Most texts need nothing of this, and a guide has hundreds of thousands: each rule runs only where it has work. */
    fun clean(text: String?): String? {
        if (text == null) return null
        val work = workFor(text)
        if (work == 0) return text.trim().takeIf { it.isNotEmpty() }
        var clean: String = text
        // Emoji, arrows and pictographs: most TVs have no glyph for them and draw an empty box.
        if (work and PICTURES != 0) clean = clean.replace(pictographs, "")
        if (work and ESCAPES != 0) clean = clean.replace(lineBreaks, "\n").replace("\\t", " ")
        clean = clean.replace(spaces, " ")
        return clean.lines().joinToString("\n") { it.trim() }.trim().takeIf { it.isNotEmpty() }
    }

    private fun workFor(text: String): Int {
        var work = 0
        var before = 'x'
        for (c in text) {
            when {
                c == '\\' -> work = work or ESCAPES
                c == '\n' || c == '\r' || c == '\t' -> work = work or SPACING
                c == ' ' -> if (before == ' ') work = work or SPACING
                c >= FIRST_PICTURE && mayBePicture(c) -> work = work or PICTURES
            }
            before = c
        }
        return work
    }

    private fun mayBePicture(c: Char): Boolean =
        c == FIRST_PICTURE || c in '\u2190'..'\u2BFF' || c in '\uD83C'..'\uD83E' || c == '\uFE0F'

    private const val FIRST_PICTURE = '\u200D'
    private const val PICTURES = 1
    private const val ESCAPES = 2
    private const val SPACING = 4
}
