package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.player.PlayFace
import tv.own.owntv.features.mobile.player.PlayFaceRules
import tv.own.owntv.features.mobile.player.PlaySigns

class PlayFaceTest {
    private val rules = PlayFaceRules()
    private val stands = PlaySigns(playing = false, buffering = false)
    private val loads = PlaySigns(playing = false, buffering = true)
    private val plays = PlaySigns(playing = true, buffering = false)

    private fun started() {
        rules.next(loads, PlayFace.WAIT)
        rules.next(plays, PlayFace.WAIT)
        rules.shown(PlayFace.PAUSE)
    }

    @Test fun `a channel on its way waits from the first moment`() {
        assertEquals(PlayFace.WAIT to 0L, rules.next(stands, PlayFace.PAUSE))
        assertEquals(PlayFace.WAIT to 0L, rules.next(loads, PlayFace.WAIT))
        assertEquals(PlayFace.PAUSE to 0L, rules.next(plays, PlayFace.WAIT))
    }

    @Test fun `the last channel still playing does not flash a pause`() {
        assertTrue(rules.next(plays, PlayFace.WAIT).second > 0)
    }

    @Test fun `play shows at once only for the viewer's own pause`() {
        started()
        assertTrue(rules.next(stands, PlayFace.PAUSE).second > 0)
        assertEquals(PlayFace.PLAY to 0L, rules.next(stands.copy(held = true), PlayFace.PAUSE))
    }

    @Test fun `a stall turns the circle and a failure offers to play`() {
        started()
        assertEquals(PlayFace.WAIT, rules.next(loads, PlayFace.PAUSE).first)
        assertEquals(PlayFace.PLAY to 0L, rules.next(stands.copy(failed = true), PlayFace.WAIT))
    }
}
