package tv.own.owntv.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishedDownloadTest {
    private val ids = setOf("first", "second")
    private val done = FinishedDownload(GUIDE, URL, guideWants(ids, AHEAD), endedAt = 1_000, written = 7)

    @Test
    fun `who waited for the same guide gets its answer`() {
        assertTrue(done.answers(GUIDE, URL, guideWants(setOf("second", "first"), AHEAD), askedAt = 10))
    }

    @Test
    fun `a request made after the end downloads anew`() {
        assertFalse(done.answers(GUIDE, URL, guideWants(ids, AHEAD), askedAt = 1_000))
    }

    @Test
    fun `another guide or address is another download`() {
        assertFalse(done.answers(GUIDE - 1, URL, guideWants(ids, AHEAD), askedAt = 10))
        assertFalse(done.answers(GUIDE, "$URL.gz", guideWants(ids, AHEAD), askedAt = 10))
    }

    @Test
    fun `channels added meanwhile need their own programmes`() {
        assertFalse(done.answers(GUIDE, URL, guideWants(ids + "third", AHEAD), askedAt = 10))
        assertFalse(done.answers(GUIDE, URL, guideWants(null, AHEAD), askedAt = 10))
    }

    @Test
    fun `the days ahead count too`() {
        assertNotEquals(guideWants(ids, AHEAD), guideWants(ids, AHEAD * 2))
        assertEquals(guideWants(null, AHEAD), guideWants(null, AHEAD))
    }

    private companion object {
        const val GUIDE = -1L
        const val URL = "http://example.com/guide.xml"
        const val AHEAD = 86_400_000L
    }
}
