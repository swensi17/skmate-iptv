package tv.own.owntv.core.parser

import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.io.Reader
import java.util.zip.GZIPInputStream

/**
 * Walks a feed from one `<channel>` or `<programme>` to the next, holding just that element: [start] until [end] in
 * [buffer]. Everything else at the top (comments, the declaration, other elements' tags) is passed over.
 */
internal class XmltvScanner(private val source: Reader) {
    enum class Kind(val tag: String) { CHANNEL("channel"), PROGRAMME("programme") }

    var buffer = CharArray(FIRST_SIZE)
        private set

    /** The `<` of the element and the place after its last `>`. */
    var start = 0
        private set
    var end = 0
        private set

    /** After the `>` of the element's own start tag. */
    var body = 0
        private set

    /** The element's end tag was there; without it the feed broke off inside. */
    var closed = false
        private set

    /** The feed's `<!DOCTYPE …>`, which says what an unknown `&name;` means. */
    var doctype = ""
        private set

    private var filled = 0
    private var over = false

    /** The next element, or null after the last one. */
    fun next(): Kind? {
        start = end
        while (true) {
            if (!seek('<')) return null
            while (filled - start < LONGEST_TAG && more()) Unit
            val kind = kindAt(start + 1)
            when {
                kind != null -> if (takeElement(kind)) return kind else start++
                startsWith(start, COMMENT) -> skipPast(COMMENT_END, COMMENT.length)
                startsWith(start, CDATA) -> skipPast(CDATA_END, CDATA.length)
                startsWith(start, DOCTYPE) -> skipDoctype()
                else -> start++
            }
        }
    }

    private fun kindAt(at: Int): Kind? = when {
        at < filled && buffer[at] == 'p' -> Kind.PROGRAMME.takeIf { isTag(at, it.tag) }
        at < filled && buffer[at] == 'c' -> Kind.CHANNEL.takeIf { isTag(at, it.tag) }
        else -> null
    }

    private fun isTag(at: Int, tag: String): Boolean {
        if (!startsWith(at, tag)) return false
        val after = at + tag.length
        return after >= filled || buffer[after] <= ' ' || buffer[after] == '>' || buffer[after] == '/'
    }

    private fun startsWith(at: Int, text: String): Boolean {
        if (at + text.length > filled) return false
        for (i in text.indices) if (buffer[at + i] != text[i]) return false
        return true
    }

    /** Moves [start] to the next [c]; what is passed is let go. */
    private fun seek(c: Char): Boolean {
        while (true) {
            val chars = buffer
            var i = start
            while (i < filled && chars[i] != c) i++
            start = i
            if (i < filled) return true
            if (!more()) {
                end = filled
                return false
            }
        }
    }

    private fun skipPast(text: String, from: Int) {
        start += from
        while (seek(text[0])) {
            while (filled - start < text.length && more()) Unit
            if (startsWith(start, text)) {
                start += text.length
                return
            }
            start++
        }
    }

    private fun skipDoctype() {
        var at = DOCTYPE.length
        var quote = 0.toChar()
        var inside = false
        while (at < LONGEST_DOCTYPE && (start + at < filled || more())) {
            val c = buffer[start + at++]
            when {
                quote != 0.toChar() -> if (c == quote) quote = 0.toChar()
                c == '"' || c == '\'' -> quote = c
                c == '[' -> inside = true
                c == ']' -> inside = false
                c == '>' && !inside -> {
                    doctype = String(buffer, start, at)
                    break
                }
            }
        }
        start += at
    }

    /** Finds [body] and [end]. False when the element is too long to be one. */
    private fun takeElement(kind: Kind): Boolean {
        var at = 1 + kind.tag.length
        var quote = 0.toChar()
        body = -1
        while (true) {
            if (start + at >= filled && !more()) return broken()
            if (at > LONGEST_ELEMENT) return false
            val c = buffer[start + at++]
            if (quote != 0.toChar()) {
                if (c == quote) quote = 0.toChar()
            } else if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '>') {
                break
            }
        }
        body = start + at
        closed = true
        end = body
        if (buffer[start + at - 2] == '/') return true
        return findClose(kind, at)
    }

    private fun findClose(kind: Kind, opened: Int): Boolean {
        var at = opened
        while (true) {
            val chars = buffer
            var i = start + at
            while (i < filled && chars[i] != '<') i++
            at = i - start
            if (at > LONGEST_ELEMENT) return false
            while (filled - start - at < LONGEST_TAG && more()) Unit
            if (start + at >= filled) {
                body = start + opened
                return broken()
            }
            val here = start + at
            when {
                buffer.getOrElse(here + 1) { ' ' } == '/' && isTag(here + 2, kind.tag) -> {
                    at = offsetPast(">", at)
                    body = start + opened
                    end = start + at
                    return true
                }
                startsWith(here, COMMENT) -> at = offsetPast(COMMENT_END, at + COMMENT.length)
                startsWith(here, CDATA) -> at = offsetPast(CDATA_END, at + CDATA.length)
                else -> at++
            }
        }
    }

    /** The feed ended inside the element: what there is of it is the element. */
    private fun broken(): Boolean {
        closed = false
        end = filled
        if (body < start || body > end) body = end
        return true
    }

    /** The offset from [start] after the next [text], the element kept whole meanwhile. */
    private fun offsetPast(text: String, from: Int): Int {
        var at = from
        while (at <= LONGEST_ELEMENT) {
            if (start + at + text.length > filled && !more()) return filled - start
            if (startsWith(start + at, text)) return at + text.length
            at++
        }
        return at
    }

    /** Reads on, keeping what is after [start]. False at the end of the feed. */
    private fun more(): Boolean {
        if (over) return false
        if (start > 0) {
            buffer.copyInto(buffer, 0, start, filled)
            filled -= start
            start = 0
        } else if (filled == buffer.size) {
            buffer = buffer.copyOf(buffer.size * 2)
        }
        val n = source.read(buffer, filled, buffer.size - filled)
        if (n < 0) {
            over = true
            return false
        }
        filled += n
        return true
    }

    private companion object {
        const val FIRST_SIZE = 32 * 1024
        const val LONGEST_TAG = 12
        const val LONGEST_DOCTYPE = 64 * 1024

        /** An element without its end tag would take the rest of the feed into memory. */
        const val LONGEST_ELEMENT = 1024 * 1024
        const val COMMENT = "<!--"
        const val COMMENT_END = "-->"
        const val CDATA = "<![CDATA["
        const val CDATA_END = "]]>"
        const val DOCTYPE = "<!DOCTYPE"
    }
}

/** The feed's text: unpacked when it is gzipped, in the encoding its first bytes or its declaration name. */
internal fun xmltvReader(input: InputStream): Reader {
    val feed = unpacked(input)
    val head = ByteArray(HEAD)
    var n = 0
    while (n < HEAD) {
        val read = feed.read(head, n, HEAD - n)
        if (read < 0) break
        n += read
    }
    fun at(i: Int) = if (i < n) head[i].toInt() and 0xFF else -1
    var mark = 0
    val encoding = when {
        at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> "UTF-8".also { mark = 3 }
        at(0) == 0xFE && at(1) == 0xFF -> "UTF-16BE".also { mark = 2 }
        at(0) == 0xFF && at(1) == 0xFE -> "UTF-16LE".also { mark = 2 }
        at(0) == 0 && at(1) == '<'.code -> "UTF-16BE"
        at(0) == '<'.code && at(1) == 0 -> "UTF-16LE"
        else -> declaredEncoding(String(head, 0, n, Charsets.ISO_8859_1)) ?: "UTF-8"
    }
    if (n > mark) feed.unread(head, mark, n - mark)
    return InputStreamReader(feed, encoding)
}

private fun declaredEncoding(head: String): String? =
    head.takeIf { it.startsWith("<?xml") }?.substringBefore("?>")?.let { ENCODING.find(it)?.groupValues?.get(1) }

private fun unpacked(input: InputStream): PushbackInputStream {
    val raw = PushbackInputStream(input, HEAD)
    val first = raw.read()
    val second = if (first >= 0) raw.read() else -1
    if (second >= 0) raw.unread(second)
    if (first >= 0) raw.unread(first)
    val gzipped = first == 0x1f && second == 0x8b
    return if (gzipped) PushbackInputStream(GZIPInputStream(raw, UNPACK_BUFFER), HEAD) else raw
}

private val ENCODING = Regex("""encoding\s*=\s*["']([^"']+)["']""")
private const val HEAD = 256
private const val UNPACK_BUFFER = 32 * 1024
