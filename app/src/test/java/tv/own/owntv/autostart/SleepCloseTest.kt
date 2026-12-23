package tv.own.owntv.autostart

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepCloseTest {

    private fun closes(
        enabled: Boolean = true,
        onTv: Boolean = true,
        screenOn: Boolean = false,
        wizardOpen: Boolean = false,
    ) = closesOnSleep(enabled, onTv, screenOn, wizardOpen)

    @Test
    fun `a sleeping box closes the app when asked to`() {
        assertTrue(closes())
    }

    @Test
    fun `it stays open when the setting is off`() {
        assertFalse(closes(enabled = false))
    }

    @Test
    fun `a box awake again, or only showing its screensaver, keeps the app`() {
        assertFalse(closes(screenOn = true))
    }

    @Test
    fun `a phone and an open wizard are left alone`() {
        assertFalse(closes(onTv = false))
        assertFalse(closes(wizardOpen = true))
    }

    @Test
    fun `boxes without the TV marks still count as a TV, phones and tablets do not`() {
        assertTrue(sleepsLikeTv(tvSystem = true, touch = true, battery = true))
        assertTrue(sleepsLikeTv(tvSystem = false, touch = false, battery = true))
        assertTrue(sleepsLikeTv(tvSystem = false, touch = true, battery = false))
        assertFalse(sleepsLikeTv(tvSystem = false, touch = true, battery = true))
    }
}
