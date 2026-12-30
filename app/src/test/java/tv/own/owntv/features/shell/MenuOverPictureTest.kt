package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.nav.MainSection

class MenuOverPictureTest {
    private fun onChannel(section: MainSection, from: MainSection = MainSection.LIVE_TV) =
        menuOverPicture(section, from, live = true, onAir = true)

    @Test fun theGuideLiesOverTheChannelAsFromThePlayersTile() {
        assertEquals(MenuOverPicture.GUIDE_OVER, onChannel(MainSection.EPG))
        val inArchive = menuOverPicture(MainSection.EPG, MainSection.LIVE_TV, live = true, onAir = false)
        assertEquals(MenuOverPicture.DOCK, inArchive)
    }

    /** The search closed the channel when opened from the menu and kept it in the corner when opened from the tile. */
    @Test fun everyOtherSectionKeepsTheChannelInItsCorner() {
        listOf(MainSection.SEARCH, MainSection.KINO, MainSection.SPORTS, MainSection.RECORDINGS)
            .forEach { assertEquals(it.name, MenuOverPicture.DOCK, onChannel(it)) }
    }

    /** Settings always over the docked picture, whatever plays: never over one still laid out at full size. */
    @Test fun settingsNeverOpenOverAFullScreenPicture() {
        for (section in listOf(MainSection.MORE, MainSection.SETTINGS)) {
            assertEquals(MenuOverPicture.DOCK, onChannel(section))
            assertEquals(MenuOverPicture.DOCK, menuOverPicture(section, MainSection.KINO, live = false, onAir = false))
        }
    }

    @Test fun theScreenThePictureCameFromOnlyClosesTheMenu() {
        assertEquals(MenuOverPicture.STAY, onChannel(MainSection.LIVE_TV))
        assertEquals(MenuOverPicture.STAY, onChannel(MainSection.SEARCH, from = MainSection.SEARCH))
    }

    @Test fun aFilmAndTheWayToTheChannelsCloseThePicture() {
        val overFilm = menuOverPicture(MainSection.SEARCH, MainSection.KINO, live = false, onAir = false)
        assertEquals(MenuOverPicture.CLOSE, overFilm)
        assertEquals(MenuOverPicture.CLOSE, onChannel(MainSection.LIVE_TV, from = MainSection.SEARCH))
    }

    @Test fun backOutOfASectionOpenedFromTheMenuLeadsToTheChannel() {
        val back = PictureReturn<String>()
        back.dockedFor(MainSection.SEARCH)
        assertEquals(false, back.entered(MainSection.SEARCH))
        assertEquals(true, back.leadsBack(MainSection.SEARCH))
        assertEquals(true, back.entered(MainSection.LIVE_TV))
    }
}
