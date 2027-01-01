package tv.own.owntv.core.update

/** One line of a release's notes as the update window shows it; [text] may still hold `**bold**`. */
data class NoteLine(val kind: Kind, val text: String) {
    enum class Kind { HEADING, POINT, TEXT }
}

/**
 * What a release says to the viewer. Its page on GitHub is written for a browser: it also lists the files, their sums
 * and the other platforms. Only the section about what is new is kept; an older release without one gives everything
 * else it says.
 */
object ReleaseNotes {
    private val HEADING = Regex("""^\s{0,3}#{1,6}\s*(.*?)[\s#]*$""")
    private val POINT = Regex("""^\s*[-*+•]\s+(.*)$""")
    private val PICTURE = Regex("""!\[[^]]*]\([^)]*\)""")
    private val LINK = Regex("""\[([^]]*)]\([^)]*\)""")
    private val ADDRESS = Regex("""<?\b(?:https?://|www\.|github\.com/|t\.me/)[^\s>)]+[>)]?""")
    private val SUM = Regex(""",?\s*(?:sha-?256:?\s*)?\b[0-9a-f]{64}\b""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("""</?[a-zA-Z][^>]*>""")
    private val SPACES = Regex("""\s{2,}""")
    private val WHATS_NEW = setOf("что нового", "what's new", "what’s new", "what is new")
    private val NOT_FOR_VIEWER = listOf("файл", "какой файл", "files", "windows", "linux", "samsung", "lg ", "virustotal")
    private const val APP_TITLE = "skmate iptv"

    private class Section(val title: String) {
        val lines = mutableListOf<NoteLine>()
    }

    fun read(notes: String): List<NoteLine> {
        val sections = sectionsOf(notes)
        sections.firstOrNull { it.title.lowercase() in WHATS_NEW && it.lines.isNotEmpty() }?.let { return it.lines }
        return sections
            .filterNot { section -> NOT_FOR_VIEWER.any { section.title.lowercase().startsWith(it) } }
            .filter { it.lines.isNotEmpty() }
            .flatMap { section ->
                val named = section.title.isNotEmpty() && !section.title.lowercase().startsWith(APP_TITLE)
                if (named) listOf(NoteLine(NoteLine.Kind.HEADING, section.title)) + section.lines else section.lines
            }
    }

    private fun sectionsOf(notes: String): List<Section> {
        val sections = mutableListOf(Section(""))
        for (line in notes.lineSequence()) {
            val title = HEADING.find(line)?.groupValues?.get(1)
            if (title != null) sections += Section(cleaned(title).orEmpty()) else lineOf(line)?.let { sections.last().lines += it }
        }
        return sections
    }

    private fun lineOf(line: String): NoteLine? {
        val point = POINT.find(line)?.groupValues?.get(1)
        val text = cleaned(point ?: line)
        return text?.let { NoteLine(if (point == null) NoteLine.Kind.TEXT else NoteLine.Kind.POINT, it) }
    }

    /** Null where nothing is left to read: a bare address with its "the full list:" says nothing on a TV. */
    private fun cleaned(line: String): String? {
        val named = line.replace(PICTURE, "").replace(LINK, "$1").replace(TAG, "").replace("`", "")
        val told = named.replace(ADDRESS, "").replace(SUM, "")
        val text = told.replace(SPACES, " ").trim()
        val cutShort = told != named && text.endsWith(":")
        return text.takeIf { it.any(Char::isLetterOrDigit) && !cutShort }
    }
}
