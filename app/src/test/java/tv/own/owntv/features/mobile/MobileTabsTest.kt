package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.mobile.MobileTab.CHANNELS
import tv.own.owntv.features.mobile.MobileTab.FAVOURITES
import tv.own.owntv.features.mobile.MobileTab.HISTORY
import tv.own.owntv.features.mobile.MobileTab.KINO
import tv.own.owntv.features.mobile.MobileTab.MOVIES
import tv.own.owntv.features.mobile.MobileTab.RECORDINGS
import tv.own.owntv.features.mobile.MobileTab.SEARCH
import tv.own.owntv.features.mobile.MobileTab.SERIES
import tv.own.owntv.features.mobile.MobileTab.SETTINGS

class MobileTabsTest {
    private val live = setOf(MainSection.LIVE_TV)
    private val all = setOf(MainSection.LIVE_TV, MainSection.MOVIES, MainSection.SERIES)

    @Test fun `the usual bar depends on films`() {
        val plain = listOf(CHANNELS, FAVOURITES, RECORDINGS, SEARCH, SETTINGS)
        assertEquals(plain, BarRules.shown(live, null))
        assertEquals("nothing to show yet", plain, BarRules.shown(emptySet(), null))
        assertEquals(listOf(CHANNELS, MOVIES, SERIES, FAVOURITES, SETTINGS), BarRules.shown(all, null))
        assertEquals(listOf(CHANNELS, SERIES, FAVOURITES, SETTINGS), BarRules.shown(all - MainSection.MOVIES, null))
    }

    @Test fun `the hall stands on the usual bar`() {
        val kino = live + MainSection.KINO
        assertEquals(listOf(CHANNELS, KINO, FAVOURITES, SEARCH, SETTINGS), BarRules.shown(kino, null))
        assertEquals(listOf(CHANNELS, MOVIES, SERIES, KINO, SETTINGS), BarRules.shown(all + MainSection.KINO, null))
        val chosen = listOf(CHANNELS, SETTINGS)
        assertEquals("a chosen bar stays", chosen, BarRules.shown(kino, chosen))
        val films = listOf(CHANNELS, SERIES, MOVIES, SEARCH, SETTINGS)
        val hall = listOf(CHANNELS, KINO, SEARCH, SETTINGS)
        assertEquals("the hall in place of films", hall, BarRules.shown(kino, films))
        assertEquals("films apart stay as chosen", films, BarRules.shown(all + MainSection.KINO, films))
    }

    @Test fun `the hall alone wears the mark of films`() {
        assertEquals(MOVIES.icon, BarRules.icon(KINO, listOf(CHANNELS, KINO, SETTINGS)))
        assertEquals(KINO.icon, BarRules.icon(KINO, listOf(CHANNELS, MOVIES, SERIES, KINO, SETTINGS)))
        assertEquals(SEARCH.icon, BarRules.icon(SEARCH, listOf(KINO, SEARCH)))
    }

    @Test fun `a chosen bar keeps its order, without hidden sections and never without settings`() {
        assertEquals(listOf(SEARCH, CHANNELS, SETTINGS), BarRules.shown(live, listOf(SEARCH, MOVIES, CHANNELS)))
        assertEquals(listOf(CHANNELS, SETTINGS), BarRules.shown(live, listOf(MOVIES, SERIES, SETTINGS)))
    }

    @Test fun `from three to five buttons`() {
        val three = listOf(CHANNELS, SEARCH, SETTINGS)
        assertFalse(BarRules.canTurn(three, CHANNELS))
        val four = BarRules.turned(three, HISTORY)
        assertEquals(listOf(CHANNELS, SEARCH, HISTORY, SETTINGS), four)
        assertFalse(BarRules.canTurn(four, SETTINGS))
        val five = BarRules.turned(four, RECORDINGS)
        assertEquals(five, BarRules.turned(five, FAVOURITES))
        assertEquals(four, BarRules.turned(five, RECORDINGS))
    }

    @Test fun `a button moves by one place and not past the ends`() {
        val tabs = listOf(CHANNELS, SEARCH, SETTINGS)
        assertEquals(listOf(SEARCH, CHANNELS, SETTINGS), BarRules.moved(tabs, SEARCH, -1))
        assertEquals(tabs, BarRules.moved(tabs, CHANNELS, -1))
        assertEquals(tabs, BarRules.moved(tabs, SETTINGS, 1))
    }

    @Test fun `the category of channels lights its own button`() {
        val tabs = listOf(CHANNELS, FAVOURITES, SEARCH, SETTINGS)
        assertEquals(FAVOURITES, BarRules.lit(tabs, MainSection.LIVE_TV, LiveKey.Favorites))
        assertEquals(CHANNELS, BarRules.lit(tabs, MainSection.LIVE_TV, LiveKey.History))
        assertEquals(CHANNELS, BarRules.lit(tabs, MainSection.HOME, LiveKey.All))
        assertEquals(FAVOURITES, BarRules.lit(tabs - CHANNELS, MainSection.LIVE_TV, LiveKey.All))
    }

    @Test fun `a swipe passes over buttons of the same page`() {
        val tabs = listOf(CHANNELS, FAVOURITES, SEARCH, SETTINGS)
        assertEquals(SEARCH, BarRules.beside(tabs, CHANNELS, 1))
        assertNull(BarRules.beside(tabs, FAVOURITES, -1))
        assertEquals(FAVOURITES, BarRules.beside(tabs, SEARCH, -1))
    }
}
