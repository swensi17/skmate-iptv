package tv.own.owntv.core.content

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.model.MediaType

class ResumePointTest {
    private fun saved(positionMs: Long, durationMs: Long) = PlaybackProgressEntity(
        profileId = 1,
        mediaType = MediaType.MOVIE,
        itemId = 1,
        positionMs = positionMs,
        durationMs = durationMs,
    )

    @Test
    fun `an unfinished title opens where it was left`() {
        assertEquals(40_000L, saved(40_000, 100_000).resumePointMs())
        assertEquals(94_999L, saved(94_999, 100_000).resumePointMs())
    }

    @Test
    fun `a finished title opens from the beginning`() {
        assertEquals(0L, saved(95_000, 100_000).resumePointMs())
        assertEquals("marked as watched by hand", 0L, saved(1, 1).resumePointMs())
    }

    @Test
    fun `an unknown length keeps the position`() {
        assertEquals(40_000L, saved(40_000, 0).resumePointMs())
        assertEquals(0L, null.resumePointMs())
    }
}
