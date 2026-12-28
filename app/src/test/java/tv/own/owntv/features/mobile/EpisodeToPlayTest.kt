package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.features.mobile.vod.inOrder
import tv.own.owntv.features.mobile.vod.toPlay

class EpisodeToPlayTest {
    private val show = listOf(episode(1, 0, 1), episode(2, 1, 2), episode(3, 1, 1), episode(4, 2, 1))

    private fun episode(id: Long, season: Int, number: Int) = EpisodeEntity(
        id = id, seriesId = 1, seasonNumber = season, episodeNumber = number, name = "e$id", streamUrl = "http://h/$id",
    )

    @Test fun `the next to watch is played`() = assertEquals(4L, toPlay(show, 4)?.id)

    @Test fun `a show seen to the end starts over from its first season`() {
        assertEquals(3L, toPlay(show, null)?.id)
        assertNull(toPlay(emptyList(), null))
    }

    @Test fun `the specials stand after the seasons`() = assertEquals(listOf(1, 2, 0), inOrder(listOf(0, 2, 1, 1)))
}
