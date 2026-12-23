package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.nav.MainSection

class PictureReturnTest {
    private val back = PictureReturn<String>()

    @Test fun settingsOpenedOverThePictureLeadStraightBackToIt() {
        back.dockedFor(MainSection.SETTINGS)
        assertFalse(back.entered(MainSection.SETTINGS))
        assertTrue(back.leadsBack(MainSection.SETTINGS))
        assertNull(back.takeClosed())
        assertTrue(back.entered(MainSection.LIVE_TV))
        assertFalse(back.entered(MainSection.LIVE_TV)) // once
    }

    @Test fun moreAndTheSettingsInsideItKeepThePictureWaiting() {
        back.dockedFor(MainSection.MORE)
        assertFalse(back.entered(MainSection.MORE))
        assertFalse(back.entered(MainSection.SETTINGS))
        assertFalse(back.leadsBack(MainSection.SETTINGS)) // one level out: More
        assertFalse(back.entered(MainSection.MORE))
        assertTrue(back.leadsBack(MainSection.MORE))
        assertTrue(back.entered(MainSection.LIVE_TV))
    }

    @Test fun anotherSectionOpensTheClosedChannelAgain() {
        back.closedFor(MainSection.EPG, "one")
        assertFalse(back.entered(MainSection.EPG))
        assertTrue(back.leadsBack(MainSection.EPG))
        assertEquals("one", back.takeClosed())
        assertFalse(back.leadsBack(MainSection.EPG))
    }

    @Test fun goingElsewhereOrPlayingSomethingElseForgetsIt() {
        back.closedFor(MainSection.MOVIES, "one")
        assertFalse(back.entered(MainSection.LIVE_TV))
        assertNull(back.takeClosed())
        back.dockedFor(MainSection.SETTINGS)
        assertFalse(back.entered(MainSection.MOVIES))
        assertFalse(back.entered(MainSection.LIVE_TV))
        back.closedFor(MainSection.MOVIES, "one")
        back.forget()
        assertFalse(back.leadsBack(MainSection.MOVIES))
        back.closedFor(MainSection.MOVIES, null) // a film was on screen, not a channel
        assertFalse(back.leadsBack(MainSection.MOVIES))
    }
}
