package tv.own.owntv.core.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity

/** Regular seasons first, Specials after the last of them — for what opens and what plays next. */
class EpisodeOrderTest {

    private fun row(id: Long, season: Int, number: Int, name: String = "Show") =
        EpisodeEntity(id = id, seriesId = 1, seasonNumber = season, episodeNumber = number, name = name, streamUrl = "u$id")

    /** A playlist lists every episode twice, under different addresses. */
    private val twice = listOf(row(1, 4, 1), row(2, 4, 2), row(3, 5, 1), row(11, 4, 1), row(12, 4, 2), row(13, 5, 1))

    @Test fun aCopyOfTheEpisodeIsNotTheNextOne() {
        assertEquals(2L, EpisodeOrder.after(twice, 1)?.id)
        assertEquals(2L, EpisodeOrder.after(twice, 11)?.id)
        assertEquals(3L, EpisodeOrder.after(twice, 12)?.id)
        assertNull(EpisodeOrder.after(twice, 3)) // its copy is not one more episode
        assertNull(EpisodeOrder.after(twice, 99))
    }

    @Test fun theQueueHoldsEachEpisodeOnceAndTheCopyThatPlays() {
        val sorted = twice.sortedWith(EpisodeOrder.episodes)
        assertEquals(listOf(1L, 2L, 3L), EpisodeOrder.played(sorted, 1).map { it.id })
        assertEquals(listOf(1L, 12L, 3L), EpisodeOrder.played(sorted, 12).map { it.id })
    }

    @Test fun anotherNameOrNoNumberIsAnotherEpisode() {
        val parts = listOf(row(1, 1, 1, "Part one"), row(2, 1, 1, "Part two"), row(3, 1, 0), row(4, 1, 0))
        assertEquals(parts, EpisodeOrder.played(parts, 1))
        assertEquals(2L, EpisodeOrder.after(parts, 1)?.id)
    }

    private fun ep(season: Int, number: Int) =
        EpisodeEntity(seriesId = 1, seasonNumber = season, episodeNumber = number, name = "", streamUrl = "u$season-$number")

    @Test
    fun specialsComeAfterTheLastRegularSeason() {
        val sorted = listOf(ep(0, 1), ep(2, 1), ep(1, 2), ep(0, 2), ep(1, 1)).sortedWith(EpisodeOrder.episodes)
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1, 0 to 1, 0 to 2), sorted.map { it.seasonNumber to it.episodeNumber })
    }

    @Test
    fun aShowOpensOnItsFirstRegularSeason() {
        assertEquals(1, EpisodeOrder.openingSeason(listOf(0, 1, 2)))
        assertEquals(3, EpisodeOrder.openingSeason(listOf(0, 3, 4)))
        assertEquals(0, EpisodeOrder.openingSeason(listOf(0))) // nothing but Specials
        assertNull(EpisodeOrder.openingSeason(emptyList()))
    }

    @Test
    fun theNextSeasonSkipsGapsThenGoesToTheSpecials() {
        val seasons = listOf(0, 1, 2, 4)
        assertEquals(2, EpisodeOrder.seasonAfter(seasons, 1))
        assertEquals(4, EpisodeOrder.seasonAfter(seasons, 2)) // season 3 is missing
        assertEquals(0, EpisodeOrder.seasonAfter(seasons, 4)) // the Specials follow the finale
        assertNull(EpisodeOrder.seasonAfter(seasons, 0)) // nothing after the Specials
        assertNull(EpisodeOrder.seasonAfter(listOf(1, 2), 2))
    }
}
