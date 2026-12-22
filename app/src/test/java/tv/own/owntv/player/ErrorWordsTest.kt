package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorWordsTest {

    @Test
    fun `a known reason is the only line`() {
        val reason = PlayerFailureReason.HTTP_404
        assertEquals(ErrorWords.REASON, errorWordsOf(PlaybackFailure.Channel, reason))
        assertEquals(ErrorWords.REASON, errorWordsOf(PlaybackFailure.LostConnection, reason))
        assertEquals(ErrorWords.REASON, errorWordsOf(PlaybackFailure.ExoPlay("2004"), reason))
    }

    @Test
    fun `with nothing known the title says it`() {
        assertEquals(ErrorWords.TITLE, errorWordsOf(null, null))
        assertEquals(ErrorWords.TITLE, errorWordsOf(PlaybackFailure.Channel, null))
        assertEquals(ErrorWords.TITLE, errorWordsOf(PlaybackFailure.LostConnection, null))
        val refused = PlaybackFailure.StreamUnavailable(customUserAgentHint = false)
        assertEquals(ErrorWords.TITLE, errorWordsOf(refused, null))
    }

    @Test
    fun `without internet nothing else is blamed`() {
        assertEquals(ErrorWords.TITLE, errorWordsOf(PlaybackFailure.NoInternet, PlayerFailureReason.NETWORK))
    }

    @Test
    fun `the provider's own words and a busy account come before the code`() {
        val code = PlayerFailureReason.HTTP_403
        assertEquals(ErrorWords.FAILURE, errorWordsOf(PlaybackFailure.Raw("Channel limit"), code))
        assertEquals(ErrorWords.FAILURE, errorWordsOf(PlaybackFailure.AccountInUse, code))
    }

    @Test
    fun `a failure that names its cause says it itself`() {
        assertEquals(ErrorWords.FAILURE, errorWordsOf(PlaybackFailure.StreamLink, null))
        val hinted = PlaybackFailure.StreamUnavailable(customUserAgentHint = true)
        assertEquals(ErrorWords.FAILURE, errorWordsOf(hinted, null))
    }
}
