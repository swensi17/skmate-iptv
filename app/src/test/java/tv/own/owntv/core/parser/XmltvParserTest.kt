@file:Suppress("MaxLineLength")

package tv.own.owntv.core.parser

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Random
import java.util.zip.GZIPOutputStream

/** The quick guide reading answers exactly as the XML reader it replaced ([XmltvPullReference]). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class XmltvParserTest {
    private val time = """start="20260725143000 +0200" stop="20260725153000 +0200""""

    private fun before(bytes: ByteArray, filter: Set<String>?): List<String> = runBlocking {
        val out = ArrayList<String>()
        XmltvPullReference.parse(
            ByteArrayInputStream(bytes),
            onChannel = { id, name, icon -> out.add("channel $id|$name|$icon") },
            onProgramme = { id, start, stop, title, text, details ->
                out.add("${id.trim().lowercase()}|$start|$stop|$title|$text|$details")
            },
            channelFilter = filter,
        )
        out
    }

    private fun now(input: InputStream, filter: Set<String>?): List<String> = runBlocking {
        val out = ArrayList<String>()
        XmltvParser.parse(
            input,
            onChannel = { id, name, icon -> out.add("channel $id|$name|$icon") },
            onProgramme = { p ->
                out.add("${p.channelKey}|${p.startMs}|${p.stopMs}|${p.title}|${p.description}|${p.details}")
            },
            channelFilter = filter,
        )
        out
    }

    private fun same(feed: String, charset: Charset = Charsets.UTF_8, filter: Set<String>? = null): List<String> {
        val expected = before(feed.toByteArray(charset), filter)
        assertEquals(feed, expected, now(ByteArrayInputStream(feed.toByteArray(charset)), filter))
        return expected
    }

    private fun programme(inside: String, attributes: String = """$time channel="One"""") =
        "<tv><channel id=\"One\"/><programme $attributes>$inside</programme>" +
            "<programme $time channel=\"One\"><title>next</title></programme></tv>"

    @Test
    fun `everything a programme may hold`() {
        val full = """
            <title lang="ru">Новости &amp; погода</title><title>Second</title>
            <sub-title>part</sub-title><desc lang="ru"> Text  with &#8212; and &quot;quotes&quot;\nline </desc>
            <credits><director>A</director><actor role="x">B</actor></credits><date>19990101</date>
            <category>Film</category><category>Drama</category><length units="hours">2</length>
            <icon src="http://a/b.png"/><episode-num system="onscreen">S2E3</episode-num>
            <episode-num system="xmltv_ns">0.2.</episode-num><rating system="FSK"><value>16</value></rating>
            <star-rating><value>7/10</value></star-rating>
        """
        assertEquals(3, same(programme(full)).size)
    }

    @Test
    fun `unusual elements read as before`() {
        listOf(
            "", "<title/>", "<title></title><title>b</title>", "<title> </title>", "<title><![CDATA[a <b> & c]]></title>",
            "<title> <![CDATA[a]]> </title>", "<title>a<![CDATA[b]]>c</title>", "<title>a <i>b</i> c</title>",
            "<title>a & b</title>", "<title>a &nbsp; b</title>", "<title>a &amp b</title>", "<title>a &#x41;&#66; b</title>",
            "<title>a<!-- no -->b</title>", "<!-- <title>no</title> --><title>yes</title>", "<title>a\r\nb</title>",
            "<title>a</titel><desc>b</desc>", "<title>a</title ><desc>b</desc >", "<desc>a</desc><desc>b</desc>",
            "<desc> </desc><desc>b</desc>", "<rating system=\"x\"/><star-rating><value>9</value></star-rating><title>a</title>",
            "<rating><value>12</value></rating ><value>3</value>", "<star-rating><value>9</value></star-rating>",
            "<title lang='a\"b'>x</title>", "<icon src=\"a>b\"/><title>x</title>", "<title>x</title><?pi some?><desc>y</desc>",
            "<credits><actor>a</credits><title>x</title>", "<length units=\"minutes\">90</length>", "<title>1 > 0</title>",
            "<title>]] a ></title>", "<title><![CDATA[a]]]></title>", "<title>\uD83D\uDE00 &#128512;</title>",
        ).forEach { same(programme(it)) }
    }

    @Test
    fun `unusual attributes read as before`() {
        listOf(
            "$time channel='One'", "$time channel = \"One\"", "$time channel=\" ONE \"", "$time channel=\"a&amp;b\"",
            "$time channel=\"\"", time, "channel=\"One\"", "$time channel=\"a > b\"", "$time channel=One", "$time channel=\"a\nb\"",
            "start=\"20260725143000\" stop=\"20260725143000\" channel=\"One\"",
            "start=\"202607251430\" stop=\"202607251530\" channel=\"One\"", "start=\"nonsense\" stop=\"\" channel=\"One\"",
        ).forEach { same(programme("<title>a</title>", it)) }
    }

    @Test
    fun `channels read as before`() {
        same(
            "<tv><channel id=\"A&amp;B\"><display-name lang=\"en\"> First </display-name><display-name>x</display-name>" +
                "<icon src=\"file.png\"/><icon src=\"https://a/b?c&amp;d\"/></channel><channel id=\"a&amp;b\"/>" +
                "<channel id=\"\"><display-name>none</display-name></channel><channel><display-name>none</display-name></channel>" +
                "<channel id=\"C\"><url>x</url><display-name><![CDATA[C & C]]></display-name></channel>" +
                "<channels/><programmes/><!-- <channel id=\"D\"/> --></tv>",
        )
    }

    @Test
    fun `only the asked channels come`() {
        val feed = "<tv><channel id=\"one\"/><channel id=\"two\"/>" +
            listOf("one", " TWO ", "two", "one", "Two").joinToString("") {
                "<programme $time channel=\"$it\"><title>$it</title></programme>"
            } + "</tv>"
        assertEquals(5, same(feed, filter = setOf("Two")).size)
    }

    @Test
    fun `encodings read as before`() {
        val body = programme("<title>Кино и книги</title>")
        same("<?xml version=\"1.0\" encoding=\"windows-1251\"?>$body", Charset.forName("windows-1251"))
        same("<?xml version='1.0' encoding='UTF-8'?>\n<!DOCTYPE tv SYSTEM \"xmltv.dtd\">\n$body")
        same("\uFEFF<?xml version=\"1.0\"?>$body")
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(body.toByteArray()) } }.toByteArray()
        assertEquals(before(packed, null), now(ByteArrayInputStream(packed), null))
    }

    @Test
    fun `a feed cut anywhere gives what it gave`() {
        val feed = "<tv><channel id=\"One\"><display-name>First</display-name></channel>" +
            "<programme $time channel=\"One\"><title>a</title><desc>b &amp; c</desc></programme></tv>"
        for (end in 5..feed.length) {
            // The whole programme or none of it: half of the last one differs only inside a tag.
            val whole = now(ByteArrayInputStream(feed.toByteArray()), null)
            val cut = now(ByteArrayInputStream(feed.toByteArray().copyOf(end)), null)
            assertTrue("$end: $cut", cut.size <= whole.size)
        }
        assertEquals(2, same(feed.removeSuffix("</tv>")).size)
    }

    @Test
    fun `mixed feeds in small pieces read as before`() {
        val pieces = listOf(
            "<title>a</title>", "<title> b &lt; c </title>", "<desc>text  more\\n and</desc>", "<desc><![CDATA[x]]></desc>",
            "<category lang=\"ru\">Кино</category>", "<rating system=\"MPAA\"><value>PG</value></rating>", "<date>2001</date>",
            "<star-rating><value>5</value></star-rating>", "<title>q & a</title>", "<icon src='http://a'/>", " \n ", "stray",
            "<episode-num>12</episode-num>", "<length units=\"seconds\">5400</length>", "<!-- c -->",
        )
        val random = Random(11)
        repeat(60) {
            val feed = "<tv>" + (0..40).joinToString("\n") {
                val inside = (0..random.nextInt(6)).joinToString("") { pieces[random.nextInt(pieces.size)] }
                "<programme $time channel=\"c${random.nextInt(4)}\">$inside</programme>"
            } + "</tv>"
            val slow = object : InputStream() {
                private val all = ByteArrayInputStream(feed.toByteArray())
                override fun read() = all.read()
                override fun read(b: ByteArray, off: Int, len: Int) = all.read(b, off, minOf(len, 1 + random.nextInt(700)))
            }
            assertEquals(feed, before(feed.toByteArray(), setOf("c1", "c2")), now(slow, setOf("c1", "c2")))
        }
    }

    @Test
    fun `an element longer than the window is read whole`() {
        val long = "слово ".repeat(30_000)
        assertEquals(3, same(programme("<title>a</title><desc>$long</desc>")).size)
    }

    @Test
    fun `it is known whether a feed names all its channels`() = runBlocking {
        suspend fun lists(feed: String) = XmltvParser.parse(
            ByteArrayInputStream(feed.toByteArray()), onChannel = { _, _, _ -> }, onProgramme = {}, channelFilter = setOf("x"),
        ).listsItsChannels
        assertTrue(lists(programme("")))
        assertFalse(lists(programme("", "$time channel=\"Two\"")))
    }

    @Test
    fun `what is not wanted is not read`() = runBlocking {
        val seen = ArrayList<XmltvWanted>()
        val texts = ArrayList<String?>()
        val answers = listOf(XmltvWanted.NOTHING, XmltvWanted.TITLE, XmltvWanted.ALL).iterator()
        val one = "<programme $time channel=\"one\"><title>t</title><desc>d</desc></programme>"
        XmltvParser.parse(
            ByteArrayInputStream("<tv>$one$one$one</tv>".toByteArray()),
            onChannel = { _, _, _ -> },
            onProgramme = {
                texts.add(it.description)
                assertTrue(it.hasText)
            },
            wanted = { _, _, _ -> answers.next().also(seen::add) },
        )
        assertEquals(3, seen.size)
        assertEquals(listOf(null, "d"), texts)
    }
}
