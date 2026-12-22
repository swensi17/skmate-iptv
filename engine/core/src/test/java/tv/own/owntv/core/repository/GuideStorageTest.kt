package tv.own.owntv.core.repository

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class GuideStorageTest {

    private val hour = 60L * 60 * 1000
    private val now = java.util.Calendar.getInstance().run {
        set(2026, 11, 1, 20, 0, 0)
        timeInMillis
    }

    @Test
    fun descriptionsStayForYesterdayTodayAndTomorrow() {
        assertTrue(EpgDescriptionWindow.keeps(now - 30 * hour, now - 29 * hour, now))
        assertTrue(EpgDescriptionWindow.keeps(now + 26 * hour, now + 27 * hour, now))
        assertFalse(EpgDescriptionWindow.keeps(now + 29 * hour, now + 30 * hour, now))
    }

    @Test
    fun aWeekBackAndAWeekAheadKeepTheirTitlesOnly() {
        assertNull(EpgDescriptionWindow.description("x", now - 6 * 24 * hour, now - 6 * 24 * hour + hour, now))
        assertNull(EpgDescriptionWindow.description("x", now + 6 * 24 * hour, now + 6 * 24 * hour + hour, now))
        assertFalse(EpgDescriptionWindow.keeps(now - 50 * hour, now - 49 * hour, now))
    }

    private fun written(bytes: ByteArray, chunk: Int): ByteArray {
        val out = ByteArrayOutputStream()
        GzipCacheStream(out).use { s -> bytes.toList().chunked(chunk).forEach { s.write(it.toByteArray()) } }
        return out.toByteArray()
    }

    @Test
    fun aPlainFeedIsStoredCompressedAndReadsBackTheSame() {
        val xml = "<tv>" + "<programme start=\"1\"><title>Новости</title></programme>".repeat(2000) + "</tv>"
        listOf(1, 7, 4096).forEach { chunk ->
            val stored = written(xml.toByteArray(), chunk)
            assertTrue(stored.size < xml.length / 5)
            assertEquals(xml, GZIPInputStream(stored.inputStream()).readBytes().decodeToString())
        }
    }

    @Test
    fun aGzippedFeedIsStoredAsItCame() {
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write("<tv/>".toByteArray()) } }.toByteArray()
        assertArrayEquals(gz, written(gz, 1))
    }

    @Test
    fun aProgrammeThePortalMovedIsReplaced() {
        val crawled = CrawledProgrammes().apply { listOf(10L, 21L, 30L).forEach { add("perviy.ru", it) } }
        assertTrue(crawled.replaces("perviy.ru", 20L))
        assertFalse(crawled.replaces("perviy.ru", 21L))
    }

    @Test
    fun whatThePortalWasNotAskedAboutStays() {
        val crawled = CrawledProgrammes().apply { listOf(10L, 30L).forEach { add("perviy.ru", it) } }
        assertFalse(crawled.replaces("perviy.ru", 5L))
        assertFalse(crawled.replaces("perviy.ru", 31L))
        assertFalse(crawled.replaces("rossiya1.ru", 20L))
    }

    @Test
    fun aProgrammeKeyTellsChannelsAndStartsApart() {
        val a = programmeKey("perviy.ru", 1_000L)
        assertEquals(a, programmeKey("perviy.ru", 1_000L))
        assertTrue(a != programmeKey("perviy.ru", 1_001L))
        assertTrue(a != programmeKey("rossiya1.ru", 1_000L))
    }
}
