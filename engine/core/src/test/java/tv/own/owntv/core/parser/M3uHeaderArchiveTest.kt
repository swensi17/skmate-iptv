package tv.own.owntv.core.parser

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Televizo lists write the archive once, on the #EXTM3U line: every entry without its own takes it. */
class M3uHeaderArchiveTest {

    private fun parse(text: String): List<M3uEntry> = runBlocking {
        val out = mutableListOf<M3uEntry>()
        M3uParser().parse(text.byteInputStream()) { out += it }
        out
    }

    @Test
    fun anEntryWithoutItsOwnArchiveTakesTheListsOne() {
        val entries = parse(
            """
            #EXTM3U catchup="shift" catchup-days="3"
            #EXTINF:-1 tvg-id="a",First
            http://h/a.m3u8
            #EXTINF:-1 tvg-id="b" catchup="append" catchup-source="?utc={utc}" catchup-days="5",Second
            http://h/b.m3u8
            """.trimIndent(),
        )
        assertEquals("shift", entries[0].catchup)
        assertEquals(3, entries[0].catchupDays)
        // One of its own: the list's archive is not mixed in.
        assertEquals("append", entries[1].catchup)
        assertEquals(5, entries[1].catchupDays)
    }

    @Test
    fun aListWithoutArchiveLeavesEntriesWithout() {
        val entries = parse(
            """
            #EXTM3U url-tvg="http://e/epg.xml"
            #EXTINF:-1 tvg-id="a",First
            http://h/a.m3u8
            """.trimIndent(),
        )
        assertNull(entries.single().catchup)
    }

    @Test
    fun theListsTvgRecIsReadAsArchiveDays() {
        val entries = parse(
            """
            #EXTM3U tvg-rec="3"
            #EXTINF:-1 tvg-id="a",First
            http://h/a.m3u8
            """.trimIndent(),
        )
        assertEquals("shift", entries.single().catchup)
        assertEquals(3, entries.single().catchupDays)
    }
}
