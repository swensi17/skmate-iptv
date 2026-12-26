package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.nav.MainSection

class MobileTabsTest {
    @Test fun `hidden sections have no tab and settings always has one`() {
        assertEquals(
            listOf(MainSection.LIVE_TV, MainSection.SERIES, MainSection.SETTINGS),
            mobileTabs(setOf(MainSection.LIVE_TV, MainSection.SERIES, MainSection.HOME)),
        )
        assertEquals(listOf(MainSection.LIVE_TV, MainSection.SETTINGS), mobileTabs(emptySet()))
    }

    @Test fun `a section without a tab opens the first one`() {
        val tabs = mobileTabs(setOf(MainSection.LIVE_TV, MainSection.MOVIES))
        assertEquals(MainSection.LIVE_TV, tabs.tabFor(MainSection.HOME))
        assertEquals(MainSection.MOVIES, tabs.tabFor(MainSection.MOVIES))
    }
}
