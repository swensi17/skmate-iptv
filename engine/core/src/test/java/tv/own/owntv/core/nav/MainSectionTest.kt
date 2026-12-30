package tv.own.owntv.core.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainSectionTest {

    @Test
    fun `sports sits right after Live TV and is a browse item`() {
        val order = MainSection.browseOrder
        assertEquals(order.indexOf(MainSection.LIVE_TV) + 1, order.indexOf(MainSection.SPORTS))
        assertTrue(MainSection.SPORTS.isBrowse)
        assertTrue(MainSection.SPORTS in MainSection.allBrowse)
    }

    @Test
    fun `sections the playlist has nothing for are not in the menu`() {
        val channelsOnly = MainSection.dynamicVisible(hasLive = true, hasMovies = false, hasSeries = false, hasSports = false)
        assertEquals(setOf(MainSection.HOME, MainSection.LIVE_TV, MainSection.EPG, MainSection.KINO), channelsOnly)
        assertEquals(MainSection.allBrowse, MainSection.dynamicVisible(true, true, true, hasSports = true))
    }

    @Test
    fun `films alone keep the channels screen, the television's first one`() {
        val films = MainSection.dynamicVisible(hasLive = false, hasMovies = true, hasSeries = false)
        assertEquals(setOf(MainSection.HOME, MainSection.LIVE_TV, MainSection.MOVIES, MainSection.KINO), films)
    }

    @Test
    fun `with nothing to judge by the whole menu shows`() {
        assertEquals(MainSection.allBrowse, MainSection.dynamicVisible(false, false, false))
    }

    @Test
    fun `sport is told by the name of a group or a channel`() {
        for (name in listOf("Спорт", "СПОРТИВНЫЕ", "Матч ТВ HD", "UK| Sports", "Eurosport 1", "beIN 4K", "TR Spor", "体育")) {
            assertTrue(name, SportNames.matches(name))
        }
        for (name in listOf("Новости", "Transport TV", "Паспорт", "Первый канал", "Kids")) {
            assertFalse(name, SportNames.matches(name))
        }
    }

    @Test
    fun `recordings are a screen of their own and never an item of the menu`() {
        assertFalse(MainSection.RECORDINGS.isBrowse)
        assertFalse(MainSection.RECORDINGS in MainSection.allBrowse)
        assertFalse(MainSection.RECORDINGS in MainSection.dynamicVisible(true, true, true))
    }

    @Test
    fun `a hidden set saved with a section the menu no longer has hides only the rest`() {
        assertEquals(MainSection.allBrowse - MainSection.MOVIES, MainSection.staticVisible(setOf("DOWNLOADS", "MOVIES")))
        assertEquals(MainSection.allBrowse, MainSection.staticVisible(setOf("DOWNLOADS")))
    }

    @Test
    fun `the hall stands for films and series, without it they stand by themselves`() {
        val all = MainSection.allBrowse
        val under = MainSection.underHall(all, isApart = false)
        assertEquals(all - MainSection.MOVIES - MainSection.SERIES, under)
        assertEquals(all, MainSection.underHall(all, isApart = true))
        assertEquals(all - MainSection.KINO, MainSection.underHall(all - MainSection.KINO, isApart = false))
        assertEquals(MainSection.KINO, MainSection.shownFor(MainSection.SERIES, under))
        assertEquals(MainSection.SERIES, MainSection.shownFor(MainSection.SERIES, all))
        assertEquals(MainSection.EPG, MainSection.shownFor(MainSection.EPG, under))
    }

    @Test
    fun `static mode hides sports only when the user hid it`() {
        // An existing user's hidden set never names SPORTS, so the update shows it.
        assertTrue(MainSection.SPORTS in MainSection.staticVisible(setOf("MOVIES", "DOWNLOADS", "GONE")))
        assertFalse(MainSection.SPORTS in MainSection.staticVisible(setOf("SPORTS")))
    }
}
