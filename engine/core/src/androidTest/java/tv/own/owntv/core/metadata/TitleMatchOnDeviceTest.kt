package tv.own.owntv.core.metadata

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** On the device itself: its regular expressions refuse what a computer's take, and one refused stops the app. */
@RunWith(AndroidJUnit4::class)
class TitleMatchOnDeviceTest {
    private fun hit(id: Int, title: String, year: Int) = MetadataSearchResult(
        tmdbId = id, type = MetadataType.MOVIE, title = title, originalTitle = title, year = year,
        overview = null, posterPath = null, popularity = id.toDouble(),
    )

    @Test
    fun namesAreMatchedOnTheDevice() {
        val hits = listOf(hit(1, "Interstellar Wars", 2016), hit(2, "Interstellar", 2014))
        assertEquals(2, TitleMatchScorer.byYear("Интерстеллар", 2014, hits)?.tmdbId)
        assertEquals(1.0, TitleMatchScorer.score("Елки 3", null, "Ёлки 3", null, null), 0.0)
    }
}
