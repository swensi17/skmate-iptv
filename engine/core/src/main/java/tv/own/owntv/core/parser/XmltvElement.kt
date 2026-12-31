package tv.own.owntv.core.parser

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.CharArrayReader
import java.io.Reader
import java.io.StringReader

/** Reads one element with a forgiving XML reader: real feeds have stray `&` and `<` and tags that do not match. */
internal object XmltvElement {
    /** The element's characters and the feed's document type, on which the meaning of unknown entities depends. */
    class Raw(val doctype: String, val chars: CharArray, val start: Int, val end: Int)

    fun channel(raw: Raw): XmltvChannel? {
        val parser = open(raw) ?: return null
        return XmltvFields.channel(parser.getAttributeValue(null, "id").orEmpty()) { next(parser) }
    }

    fun programme(
        raw: Raw,
        into: XmltvProgramme,
        filter: Set<String>?,
        wanted: (String, Long, Long) -> XmltvWanted,
    ): XmltvElementReader.Answer {
        val parser = open(raw) ?: return XmltvElementReader.Answer.LEFT_OUT
        into.channelKey = parser.getAttributeValue(null, "channel").orEmpty().trim().lowercase()
        if (filter != null && into.channelKey !in filter) return XmltvElementReader.Answer.OTHER_CHANNEL
        into.startMs = parseXmltvTime(parser.getAttributeValue(null, "start"))
        into.stopMs = parseXmltvTime(parser.getAttributeValue(null, "stop"))
        if (into.channelKey.isEmpty() || into.startMs <= 0 || into.stopMs <= into.startMs) {
            return XmltvElementReader.Answer.LEFT_OUT
        }
        val want = wanted(into.channelKey, into.startMs, into.stopMs)
        if (want == XmltvWanted.NOTHING) return XmltvElementReader.Answer.LEFT_OUT
        XmltvFields.programme(into, want) { next(parser) }
        return XmltvElementReader.Answer.READ
    }

    /** On the element's own start tag. */
    private fun open(raw: Raw): XmlPullParser? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        runCatching { parser.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
        parser.setInput(AfterDoctype(raw))
        while (parser.eventType != XmlPullParser.START_TAG) {
            if (parser.eventType == XmlPullParser.END_DOCUMENT) return null
            parser.next()
        }
        return parser
    }

    private fun next(parser: XmlPullParser): XmltvTag? {
        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> return Pulled(parser, parser.name)
                XmlPullParser.END_TAG -> return Pulled(parser, "/${parser.name}")
                XmlPullParser.END_DOCUMENT -> return null
            }
        }
    }

    private class Pulled(private val parser: XmlPullParser, override val name: String) : XmltvTag {
        override fun attribute(name: String): String? = parser.getAttributeValue(null, name)

        /** Until the matching end tag, tolerating children, where `nextText` would throw. */
        override fun text(): String {
            val text = StringBuilder()
            var depth = 1
            while (depth > 0) {
                when (parser.next()) {
                    XmlPullParser.TEXT -> if (depth == 1) parser.text?.let(text::append)
                    XmlPullParser.START_TAG -> depth++
                    XmlPullParser.END_TAG -> depth--
                    XmlPullParser.END_DOCUMENT -> break
                }
            }
            return text.toString()
        }
    }

    private class AfterDoctype(raw: Raw) : Reader() {
        private val doctype = StringReader(raw.doctype)
        private val element = CharArrayReader(raw.chars, raw.start, raw.end - raw.start)

        override fun read(buffer: CharArray, offset: Int, length: Int): Int =
            doctype.read(buffer, offset, length).takeIf { it > 0 } ?: element.read(buffer, offset, length)

        override fun close() = Unit
    }
}
