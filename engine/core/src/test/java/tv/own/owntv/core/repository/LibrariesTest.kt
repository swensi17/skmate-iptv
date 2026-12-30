package tv.own.owntv.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.setup.isFilmsOnly
import tv.own.owntv.core.sync.SyncCounts

class LibrariesTest {
    private val on = (1L..3L).map { SourceEntity(id = it, name = "P$it", type = SourceType.M3U, url = "https://p.test/$it") }
    private fun shown(chosen: Long, libraries: Set<Long>) = shownOf(on, chosen, libraries).map { it.id }

    @Test
    fun `a library is there whichever playlist is chosen`() {
        assertEquals(listOf(1L, 3L), shown(1, setOf(3)))
        assertEquals(listOf(1L, 2L, 3L), shown(-1, setOf(3)))
        assertEquals("a library is not a playlist to choose", listOf(1L, 2L, 3L), shown(3, setOf(3)))
        assertEquals("the chosen one is off", listOf(1L, 2L, 3L), shown(9, emptySet()))
    }

    @Test
    fun `nine films of ten make a library`() {
        assertTrue(SyncCounts(channels = 10, movies = 60, series = 30).isFilmsOnly)
        assertFalse(SyncCounts(channels = 20, movies = 80, series = 0).isFilmsOnly)
        assertFalse(SyncCounts(channels = 0, movies = 0, series = 0).isFilmsOnly)
    }
}
