package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity

/** The episode picker of the player: the seasons in watching order, the rows by number and name. */
class FilmExtrasTest {
    private fun episode(season: Int, number: Int, name: String = "") = EpisodeEntity(
        id = season * 100L + number, seriesId = 1, remoteId = "$season-$number", seasonNumber = season,
        episodeNumber = number, name = name, streamUrl = "http://example.test/$season/$number",
    )

    @Test
    fun `the specials stand after the last season`() {
        assertEquals(listOf(1, 2, 0), seasonsOf(listOf(episode(0, 1), episode(2, 1), episode(1, 2), episode(1, 1))))
        assertEquals(emptyList<Int>(), seasonsOf(emptyList()))
    }

    @Test
    fun `an episode is told by its number and its own name`() {
        assertEquals("3. Harbour", episodeLine(episode(1, 3, "Lost S01E03 Harbour"), "Lost", "Episode 3"))
        assertEquals("Episode 3", episodeLine(episode(1, 3, "Lost S01E03"), "Lost", "Episode 3"))
        assertEquals("Episode 3", episodeLine(episode(1, 3, "Lost"), "Lost", "Episode 3"))
        assertEquals("Part 3", episodeLine(episode(1, 3, "Lost - Part 3"), "Lost", "Episode 3"))
        assertEquals("3. Apollo 13", episodeLine(episode(1, 3, "Apollo 13"), "Lost", "Episode 3"))
    }
}
