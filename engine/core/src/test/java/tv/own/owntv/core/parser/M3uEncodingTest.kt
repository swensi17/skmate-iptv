package tv.own.owntv.core.parser

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A list saved by Notepad is UTF-16 and one cut short has stray zero bytes: both must still open. */
class M3uEncodingTest {

    private val list = "#EXTM3U url-tvg=\"http://e/epg.xml\"\r\n#EXTINF:-1 tvg-id=\"a\",Первый канал\r\nhttp://h/a.m3u8\r\n" +
        "#EXTINF:-1 tvg-id=\"b\",Second\r\nhttp://h/b.m3u8\r\n"

    private fun parse(bytes: ByteArray): Pair<M3uHeader, List<M3uEntry>> = runBlocking {
        val out = mutableListOf<M3uEntry>()
        val header = M3uParser().parse(bytes.inputStream()) { out += it }
        header to out
    }

    private fun check(bytes: ByteArray) {
        val (header, entries) = parse(bytes)
        assertEquals("http://e/epg.xml", header.urlTvg)
        assertEquals(listOf("Первый канал", "Second"), entries.map { it.name })
        assertEquals(listOf("http://h/a.m3u8", "http://h/b.m3u8"), entries.map { it.streamUrl })
    }

    @Test fun utf16WithMarkLittleEndian() = check(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.toByteArray(Charsets.UTF_16LE))

    @Test fun utf16WithMarkBigEndian() = check(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + list.toByteArray(Charsets.UTF_16BE))

    @Test fun utf16WithoutMark() = check(list.toByteArray(Charsets.UTF_16LE))

    @Test fun utf8WithMark() = check(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + list.toByteArray())

    private fun gzipped(bytes: ByteArray) = java.io.ByteArrayOutputStream()
        .also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    @Test fun gzippedFile() = check(gzipped(list.toByteArray()))

    private fun starts(bytes: ByteArray) = runBlocking { startsAsPlaylist(bytes.inputStream()) }

    @Test
    fun theCheckBeforeAddingTakesWhatTheParserTakes() {
        assertTrue(starts(list.toByteArray()))
        assertTrue(starts(gzipped(list.toByteArray())))
        assertTrue(starts(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.toByteArray(Charsets.UTF_16LE)))
        assertTrue(starts("#EXTINF:-1,One\nhttp://h/a.m3u8\n".toByteArray())) // no #EXTM3U line
        assertTrue(starts("# made by hand\n#EXTM3U\n".toByteArray()))
        assertFalse(starts("<html><body>Login</body></html>".toByteArray()))
        assertFalse(starts(ByteArray(0)))
    }

    /** A network that hands the list over in crumbs: the first read alone says nothing yet. */
    @Test
    fun theCheckReadsOnWhenTheFirstBytesAreFew() {
        val crumbs = object : java.io.FilterInputStream(list.toByteArray().inputStream()) {
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(len, 2))
        }
        assertTrue(runBlocking { startsAsPlaylist(crumbs) })
    }

    @Test fun windows1251() = check(list.toByteArray(charset("windows-1251")))

    @Test fun blankLinesBetween() = check(list.replace("\r\n", "\r\n\r\n \r\n").toByteArray())

    @Test fun directivesInSmallLetters() = check(list.replace("#EXTM3U", "#extm3u").replace("#EXTINF", "#extinf").toByteArray())

    /** One letter broken in a UTF-8 list, or a Western list with single accented letters, is not Windows-1251. */
    @Test
    fun aBrokenLetterDoesNotTurnTheWholeListRussian() {
        val broken = list.toByteArray().toMutableList().also { it.add(it.indexOf(0xD0.toByte()), 0xD0.toByte()) }
        assertTrue(parse(broken.toByteArray()).second.first().name.endsWith("ервый канал"))
        val western = "#EXTM3U\n#EXTINF:-1,M\u00FCnchen\nhttp://h/m\n".toByteArray(Charsets.ISO_8859_1)
        assertEquals("M\uFFFDnchen", parse(western).second.single().name)
    }

    @Test fun lineEndingsOfOnlyCarriageReturn() = check(list.replace("\r\n", "\r").toByteArray())

    @Test fun strayZeroBytes() = check(list.replace("http://h/a", "http://h/\u0000a").toByteArray())
}
