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

    @Test fun theRecordingsOpenedFromTheSettingsKeepThePictureWaiting() {
        back.dockedFor(MainSection.SETTINGS)
        assertFalse(back.entered(MainSection.SETTINGS))
        assertFalse(back.entered(MainSection.RECORDINGS))
        assertFalse(back.leadsBack(MainSection.RECORDINGS)) // one level out: the settings
        assertFalse(back.entered(MainSection.SETTINGS))
        assertTrue(back.leadsBack(MainSection.SETTINGS))
        assertTrue(back.entered(MainSection.LIVE_TV))
    }

    @Test fun theRecordingsOpenedOverThePictureLeadStraightBackToIt() {
        back.dockedFor(MainSection.RECORDINGS)
        assertFalse(back.entered(MainSection.RECORDINGS))
        assertTrue(back.leadsBack(MainSection.RECORDINGS))
        assertTrue(back.entered(MainSection.LIVE_TV))
    }

    @Test fun anotherSectionOpensTheClosedChannelAgain() {
        back.closedFor(MainSection.EPG, "one")
        assertFalse(back.entered(MainSection.EPG))
        assertTrue(back.leadsBack(MainSection.EPG))
        assertEquals("one", back.takeClosed())
        assertFalse(back.leadsBack(MainSection.EPG))
    }

    @Test fun aDockedPictureThatClosesOpensItsChannelAgain() {
        back.dockedFor(MainSection.MORE)
        back.entered(MainSection.MORE)
        back.entered(MainSection.SETTINGS)
        back.closeDocked("one") // the mini player was switched off in Settings
        assertFalse(back.entered(MainSection.MORE))
        assertTrue(back.leadsBack(MainSection.MORE))
        assertEquals("one", back.takeClosed())
        back.closeDocked("two") // nothing was docked
        assertNull(back.takeClosed())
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
        back.closedFor(MainSection.MOVIES, null) // nothing that opens again
        assertFalse(back.leadsBack(MainSection.MOVIES))
    }

    @Test fun aClosedRecordingIsKnownToWaitUntilItOpensAgain() {
        back.closedFor(MainSection.SETTINGS, "recording")
        assertEquals("recording", back.closed)
        assertFalse(back.entered(MainSection.RECORDINGS)) // looked at from the settings: still waiting
        assertFalse(back.entered(MainSection.SETTINGS))
        assertEquals("recording", back.takeClosed())
        assertNull(back.closed)
        assertFalse(back.entered(MainSection.RECORDINGS))
    }

    @Test fun aFilmClosedForTheChannelsOpensAgainFromThem() {
        back.closedFor(MainSection.LIVE_TV, "film")
        assertFalse(back.entered(MainSection.LIVE_TV)) // no docked picture grows back here
        assertTrue(back.leadsBack(MainSection.LIVE_TV))
        assertEquals("film", back.takeClosed())
    }
}
