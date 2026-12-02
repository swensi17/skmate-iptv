package tv.own.owntv.core.parser

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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

    @Test fun lineEndingsOfOnlyCarriageReturn() = check(list.replace("\r\n", "\r").toByteArray())

    @Test fun strayZeroBytes() = check(list.replace("http://h/a", "http://h/\u0000a").toByteArray())
}
