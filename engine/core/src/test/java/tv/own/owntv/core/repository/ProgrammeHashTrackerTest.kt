package tv.own.owntv.core.repository

import java.lang.reflect.Proxy
import java.util.Objects
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.entity.EpgHashProjection
import tv.own.owntv.core.database.entity.programmeContentHash
import tv.own.owntv.core.parser.EpgDetails

/** What of a guide read again is written: a daily refresh rewrote a sixth of the rows for nothing. */
class ProgrammeHashTrackerTest {
    private val full = programmeContentHash("News", "What happened", 200L, EpgDetails.NONE)
    private val bare = programmeContentHash("News", null, 200L, EpgDetails.NONE)

    private fun stored(hash: Int): ProgrammeHashTracker {
        val dao = Proxy.newProxyInstance(EpgDao::class.java.classLoader, arrayOf(EpgDao::class.java)) { _, _, _ ->
            listOf(EpgHashProjection(id = 5, epgChannelId = "one", startMs = 100, stopMs = 200, contentHash = hash))
        } as EpgDao
        return ProgrammeHashTracker(dao, 1L, freshSource = false, maxEntries = 100)
    }

    @Test
    fun `yesterday's programme whose text was cleared is not written again`() = runBlocking {
        assertSame(ProgrammeDecision.Unchanged, stored(full).observe("one", 100, 200, hash = bare, earlier = full))
        assertSame(ProgrammeDecision.Unchanged, stored(bare).observe("one", 100, 200, hash = bare, earlier = full))
    }

    @Test
    fun `another text at the same time leaves the indexes alone`() = runBlocking {
        val decision = stored(bare).observe("one", 100, 200, hash = full, earlier = full) as ProgrammeDecision.Changed
        assertEquals(5L, decision.id)
        assertTrue(decision.sameTimes)
    }

    @Test
    fun `a programme that ends at another time is written whole`() = runBlocking {
        val decision = stored(full).observe("one", 100, 260, hash = 1, earlier = 1) as ProgrammeDecision.Changed
        assertFalse(decision.sameTimes)
    }

    @Test
    fun `a new programme is new`() = runBlocking {
        assertSame(ProgrammeDecision.New, stored(full).observe("one", 300, 400, hash = full, earlier = full))
    }

    @Test
    fun `the hash is the one the stored rows have`() {
        val details = EpgDetails("Film", 1999, "FSK 16", 95, "S1 E3")
        assertEquals(Objects.hash("a", "b", 7L, "Film", 1999, "FSK 16", 95, "S1 E3"), programmeContentHash("a", "b", 7L, details))
        assertEquals(Objects.hash("a", null, 1L shl 40, null, null, null, null, null), programmeContentHash("a", null, 1L shl 40, EpgDetails.NONE))
    }

    @Test
    fun `a feed that lists its channels is not opened for others`() = runBlocking {
        assertEquals(emptySet<String>(), askedOf(setOf("x", "y"), { listOf("one", "two") }, listsAll = true))
        assertEquals(setOf("two"), askedOf(setOf("x", "two"), { listOf("one", "two") }, listsAll = true))
        assertEquals("unknown: it has to be read", setOf("x"), askedOf(setOf("x"), { listOf("one") }, listsAll = false))
    }
}
