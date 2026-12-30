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

    /** The end of what is read to tell the encoding may fall on any letter, "я" at the very last byte among them. */
    @Test
    fun aLongWindows1251ListOpensWhereverTheFirstPieceEnds() {
        val head = "#EXTM3U\n#EXTINF:-1,"
        val name = "я".repeat(64 * 1024)
        val entries = parse("$head$name\nhttp://h/a\n".toByteArray(charset("windows-1251"))).second
        assertEquals(name, entries.single().name)
    }

    /** What an address of a channel answers when it is added as a list: bytes with no end, and here no line either. */
    private class Endless(private val byte: Int) : java.io.InputStream() {
        var given = 0L

        override fun read(): Int = byte.also { given++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            check(given < LIMIT) { "read on for good" }
            b.fill(byte.toByte(), off, off + len)
            given += len
            return len
        }

        private companion object {
            const val LIMIT = 64L * 1024 * 1024
        }
    }

    @Test
    fun aStreamThatNeverEndsIsNoPlaylist() = runBlocking {
        for (byte in listOf(0x47, '\n'.code)) {
            assertFalse(M3uParser().parse(Endless(byte)) { error("no entries here") }.isPlaylist)
        }
    }

    /** Lines cut by the pieces the text is read in, with every kind of line end. */
    @Test
    fun aLongListKeepsEveryLine() {
        for (end in listOf("\n", "\r\n", "\r")) {
            val text = "#EXTM3U$end" + (1..5_000).joinToString("") { "#EXTINF:-1,Channel $it${end}http://h/$it$end" }
            val entries = parse(text.toByteArray()).second
            assertEquals((1..5_000).map { "Channel $it" to "http://h/$it" }, entries.map { it.name to it.streamUrl })
        }
    }

    @Test
    fun theLastLineNeedsNoEnd() =
        assertEquals("http://h/a", parse("#EXTINF:-1,One\nhttp://h/a".toByteArray()).second.single().streamUrl)

    @Test
    fun aLineOfManyMegabytesDoesNotTakeTheNextOnes() {
        val text = "#EXTM3U\n#" + "x".repeat(3 * 1024 * 1024) + "\n#EXTINF:-1,One\nhttp://h/a\n"
        assertEquals("One", parse(text.toByteArray()).second.single().name)
    }
}
