package tv.own.owntv.core.parser

import android.util.Log
import java.io.IOException

/** A `<channel>`: its id as written, the first name, and the logo when it is an address. */
internal class XmltvChannel(val id: String, val name: String?, val icon: String?)

/** Where the texts and attributes of an element's children come from: the fast reading here or an XML reader. */
internal interface XmltvTag {
    val name: String

    fun attribute(name: String): String?

    /** The element's own text, without what its children hold. Reads past its end. */
    fun text(): String
}

/**
 * Takes apart the element an [XmltvScanner] stands on. Written for the usual shape: quoted attributes, plain text or
 * one CDATA inside a child, the five named entities and numbers. Anything else in an element raises [Unusual], and
 * [XmltvElement] reads that element again with an XML reader, so the answer is the same, only slower.
 */
internal class XmltvElementReader(private val scanner: XmltvScanner) {
    enum class Answer { READ, OTHER_CHANNEL, LEFT_OUT }

    /** How many elements needed the slow way. */
    var unusual = 0
        private set

    private var chars = scanner.buffer
    private var at = 0
    private var stop = 0
    private var ended = false
    private val decoded = StringBuilder()
    private val tag = Tag()
    private val following: () -> XmltvTag? = ::nextTag

    // Programmes come channel by channel: the id is looked up once for all of a channel's.
    private var lastChannel = ""
    private var lastKey = ""
    private var lastAsked = false

    fun channel(): XmltvChannel? = usual { readChannel() } ?: slow { XmltvElement.channel(it) }

    fun programme(
        into: XmltvProgramme,
        filter: Set<String>?,
        wanted: (String, Long, Long) -> XmltvWanted,
    ): Answer = usual { readProgramme(into, filter, wanted) } ?: slow { element ->
        XmltvElement.programme(element, into, filter, wanted)
    } ?: Answer.LEFT_OUT

    private inline fun <T : Any> usual(read: () -> T): T? = try {
        chars = scanner.buffer
        if (scanner.closed) read() else null
    } catch (_: Unusual) {
        null
    } catch (_: IndexOutOfBoundsException) {
        null
    }

    private inline fun <T : Any> slow(read: (XmltvElement.Raw) -> T?): T? {
        unusual++
        return try {
            read(XmltvElement.Raw(scanner.doctype, scanner.buffer, scanner.start, scanner.end))
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            // A single bad element is left out, the rest of the feed goes on.
            Log.w("XmltvParser", "Skipping malformed element", e)
            null
        }
    }

    private fun readProgramme(
        into: XmltvProgramme,
        filter: Set<String>?,
        wanted: (String, Long, Long) -> XmltvWanted,
    ): Answer {
        tag.open(scanner.start)
        tag.span("channel")?.let { useChannel(it.first, it.last + 1, filter) } ?: useChannel(0, 0, filter)
        into.channelKey = lastKey
        if (!lastAsked) return Answer.OTHER_CHANNEL
        into.startMs = tag.time("start")
        into.stopMs = tag.time("stop")
        if (lastKey.isEmpty() || into.startMs <= 0 || into.stopMs <= into.startMs) return Answer.LEFT_OUT
        val want = wanted(lastKey, into.startMs, into.stopMs)
        if (want == XmltvWanted.NOTHING) return Answer.LEFT_OUT
        enterBody()
        XmltvFields.programme(into, want, following)
        return Answer.READ
    }

    private fun readChannel(): XmltvChannel {
        tag.open(scanner.start)
        val id = tag.attribute("id").orEmpty()
        enterBody()
        return XmltvFields.channel(id, following)
    }

    private fun enterBody() {
        at = scanner.body
        stop = scanner.end
        ended = tag.selfClosed
    }

    private fun useChannel(from: Int, to: Int, filter: Set<String>?) {
        if (to - from == lastChannel.length && from != to && sameAs(from, lastChannel)) return
        lastKey = value(from, to).trim().lowercase()
        lastChannel = String(chars, from, to - from)
        lastAsked = filter == null || lastKey in filter
    }

    /** The next start tag inside the element ([XmltvFields.Step]), whatever its depth. */
    private fun nextTag(): XmltvTag? {
        while (!ended) {
            while (at < stop && chars[at] != '<') at++
            if (at + 1 >= stop) throw Unusual
            when (chars[at + 1]) {
                '/' -> {
                    val from = at + 2
                    while (at < stop && chars[at] != '>') at++
                    tag.closing(from, at++)
                    if (tag.isClosing && at >= stop) ended = true
                    return tag
                }
                '!', '?' -> throw Unusual
                else -> {
                    tag.open(at)
                    at = tag.after
                    return tag
                }
            }
        }
        return null
    }

    private fun sameAs(from: Int, text: String): Boolean {
        for (i in text.indices) if (chars[from + i] != text[i]) return false
        return true
    }

    /** The characters with their entities resolved. */
    private fun value(from: Int, to: Int): String {
        var plain = true
        for (i in from until to) {
            val c = chars[i]
            if (c == '&') plain = false
            if (c == '\r') throw Unusual
        }
        if (plain) return String(chars, from, to - from)
        decoded.setLength(0)
        var i = from
        while (i < to) {
            val c = chars[i++]
            if (c != '&') {
                decoded.append(c)
                continue
            }
            var semicolon = i
            while (semicolon < to && semicolon - i <= LONGEST_ENTITY && chars[semicolon] != ';') semicolon++
            if (semicolon >= to || chars[semicolon] != ';') throw Unusual
            decoded.appendCodePoint(entity(String(chars, i, semicolon - i)))
            i = semicolon + 1
        }
        return decoded.toString()
    }

    private fun entity(name: String): Int = when (name) {
        "amp" -> '&'.code
        "lt" -> '<'.code
        "gt" -> '>'.code
        "quot" -> '"'.code
        "apos" -> '\''.code
        else -> {
            val number = when {
                name.startsWith("#x") -> name.substring(2).toIntOrNull(HEX)
                name.startsWith("#") -> name.substring(1).toIntOrNull()
                else -> null
            }
            number?.takeIf { it > 0 && Character.isValidCodePoint(it) } ?: throw Unusual
        }
    }

    /** A tag at some place of the element. One object for all of them: it is read before the next is opened. */
    private inner class Tag : XmltvTag {
        override var name = ""
        var after = 0
        var selfClosed = false
        var isClosing = false
        private var nameEnd = 0

        /** The name of a closing tag is given with a slash before it. */
        fun closing(from: Int, to: Int) {
            if (to > from && chars[to - 1] <= ' ') throw Unusual
            isClosing = true
            name = CLOSING[length(from, to)]?.firstOrNull { sameAs(from, it.name) }?.slashed ?: "/"
            after = to + 1
        }

        fun open(from: Int) {
            isClosing = false
            var i = from + 1
            while (isNameChar(chars[i])) i++
            nameEnd = i
            if (i == from + 1 || (chars[i] > ' ' && chars[i] != '>' && chars[i] != '/')) throw Unusual
            name = nameOf(from + 1, i)
            var quote = 0.toChar()
            while (true) {
                val c = chars[i]
                if (quote != 0.toChar()) {
                    if (c == quote) quote = 0.toChar()
                } else if (c == '"' || c == '\'') {
                    quote = c
                } else if (c == '>') {
                    break
                }
                if (++i >= scanner.end) throw Unusual
            }
            selfClosed = chars[i - 1] == '/'
            after = i + 1
            // Its end tag has a meaning of its own, and there is none here.
            if (selfClosed && name == "rating") throw Unusual
        }

        /** Where the attribute's value stands between its quotes. */
        fun span(attribute: String): IntRange? {
            var i = nameEnd
            var found: IntRange? = null
            while (true) {
                while (chars[i] <= ' ') i++
                if (chars[i] == '>') return found
                if (chars[i] == '/' && chars[i + 1] == '>') return found
                val from = i
                while (isNameChar(chars[i])) i++
                val to = i
                while (chars[i] <= ' ') i++
                if (to == from || chars[i] != '=') throw Unusual
                i++
                while (chars[i] <= ' ') i++
                val quote = chars[i]
                if (quote != '"' && quote != '\'') throw Unusual
                val value = ++i
                while (chars[i] != quote) {
                    if (chars[i] < ' ' || chars[i] == '<') throw Unusual
                    i++
                }
                if (found == null && to - from == attribute.length && sameAs(from, attribute)) found = value until i
                i++
            }
        }

        override fun attribute(name: String): String? = span(name)?.let { value(it.first, it.last + 1) }

        fun time(attribute: String): Long =
            span(attribute)?.let { parseXmltvTime(chars, it.first, it.last + 1) } ?: 0L

        override fun text(): String {
            if (selfClosed) return ""
            var from = after
            var to = from
            while (chars[to] != '<') if (++to >= stop) throw Unusual
            val cdata = chars[to + 1] == '!'
            val text = if (cdata) {
                if (!blank(from, to) || !sameAs(to, CDATA)) throw Unusual
                from = to + CDATA.length
                to = from
                while (!(chars[to] == ']' && chars[to + 1] == ']' && chars[to + 2] == '>')) {
                    if (chars[to] == '\r' || to + CDATA_TAIL >= stop) throw Unusual
                    to++
                }
                val inside = String(chars, from, to - from)
                to += CDATA_TAIL
                from = to
                while (chars[to] != '<') if (++to >= stop) throw Unusual
                if (!blank(from, to)) throw Unusual
                inside
            } else {
                value(from, to)
            }
            val end = to + 2 + name.length
            if (end >= stop || chars[to + 1] != '/' || !sameAs(to + 2, name) || chars[end] != '>') throw Unusual
            at = end + 1
            return text
        }

        private fun blank(from: Int, to: Int): Boolean {
            for (i in from until to) if (chars[i] > ' ') return false
            return true
        }

        private fun nameOf(from: Int, to: Int): String =
            KNOWN[length(from, to)]?.firstOrNull { sameAs(from, it) } ?: String(chars, from, to - from)

        private fun length(from: Int, to: Int) = to - from
    }

    private class Closing(val name: String) {
        val slashed = "/$name"
    }

    private object Unusual : RuntimeException() {
        private fun readResolve(): Any = Unusual

        override fun fillInStackTrace(): Throwable = this
    }

    private companion object {
        const val HEX = 16
        const val LONGEST_ENTITY = 9
        const val CDATA = "<![CDATA["
        const val CDATA_TAIL = 3

        /** Names met in every programme, so that reading them makes no strings. */
        val KNOWN = listOf(
            "title", "sub-title", "desc", "category", "date", "rating", "value", "length", "episode-num", "icon",
            "credits", "actor", "director", "country", "star-rating", "display-name", "programme", "channel", "url",
        ).groupBy { it.length }
        val CLOSING = listOf("rating", "programme", "channel").map(::Closing).groupBy { it.name.length }

        fun isNameChar(c: Char): Boolean =
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' || c == ':' || c == '.'
    }
}

/** Which children of a channel or a programme are used, and how: the same for both ways of reading. */
internal object XmltvFields {
    /**
     * Fills [into] from the tags [next] gives, end tags with a slash before their name. A tag nobody reads the text
     * of is passed, and what is inside it follows.
     */
    fun programme(into: XmltvProgramme, want: XmltvWanted, next: () -> XmltvTag?) {
        into.title = ""
        into.description = null
        into.hasText = false
        var described = false
        // Made only when a programme has something besides a title and a text: most feeds carry nothing more.
        var details: Details? = null
        while (true) {
            val tag = next() ?: break
            when (tag.name) {
                "title" -> if (into.title.isEmpty()) into.title = tag.text().trim()
                "desc" -> if (!described) {
                    val text = tag.text()
                    into.description = if (want == XmltvWanted.ALL) EpgText.clean(text) else null
                    into.hasText = into.description != null || (want != XmltvWanted.ALL && text.isNotBlank())
                    described = into.hasText
                }
                "/programme" -> break
                "/rating" -> details?.inRating = false
                else -> if (tag.name[0] != '/') (details ?: Details().also { details = it }).take(tag)
            }
        }
        if (into.title.isEmpty()) into.title = "—"
        into.details = details?.result() ?: EpgDetails.NONE
    }

    fun channel(id: String, next: () -> XmltvTag?): XmltvChannel {
        var name: String? = null
        var icon: String? = null
        while (true) {
            val tag = next() ?: break
            when (tag.name) {
                "display-name" -> if (name == null) name = tag.text().trim().takeIf { it.isNotBlank() }
                // Some feeds put local paths or junk here, and what cannot be loaded would blank the logo.
                "icon" -> if (icon == null) {
                    icon = tag.attribute("src")?.trim()
                        ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                }
                "/channel" -> break
            }
        }
        return XmltvChannel(id, name, icon)
    }

    /** Collects one programme's optional details; each field keeps the first value the feed gives. */
    private class Details {
        private var categories: ArrayList<String>? = null
        private var year: Int? = null
        private var rating: String? = null
        private var ratingSystem: String? = null
        var inRating = false
        private var lengthMin: Int? = null
        private var episode: String? = null

        fun take(tag: XmltvTag) {
            when (tag.name) {
                "category" -> {
                    val list = categories ?: ArrayList<String>(2).also { categories = it }
                    if (list.size < EpgDetails.MAX_CATEGORIES * 2) list.add(tag.text())
                }
                "date" -> if (year == null) year = XmltvDetailRules.year(tag.text())
                "rating" -> if (rating == null) {
                    inRating = true
                    ratingSystem = tag.attribute("system")
                }
                // <value> also sits inside <star-rating>; only the age rating's is wanted.
                "value" -> if (inRating && rating == null) rating = XmltvDetailRules.rating(ratingSystem, tag.text())
                "length" -> if (lengthMin == null) {
                    val units = tag.attribute("units")
                    lengthMin = XmltvDetailRules.lengthMinutes(tag.text(), units)
                }
                "episode-num" -> {
                    val system = tag.attribute("system")
                    val parsed = XmltvDetailRules.episode(system, tag.text())
                    // xmltv_ns is normalised ("S1 E3"), so it wins over a broadcaster's own form.
                    if (parsed != null && (episode == null || system.equals("xmltv_ns", true))) episode = parsed
                }
            }
        }

        fun result(): EpgDetails =
            if (categories == null && year == null && rating == null && lengthMin == null && episode == null) {
                EpgDetails.NONE
            } else {
                EpgDetails(categories?.let(XmltvDetailRules::categories), year, rating, lengthMin, episode)
            }
    }
}
