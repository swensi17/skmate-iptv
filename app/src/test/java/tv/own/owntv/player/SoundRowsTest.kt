package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundRowsTest {

    @Test
    fun `a channel has its volume and the sync`() {
        assertEquals(
            listOf(SoundRow.VOLUME, SoundRow.SYNC, SoundRow.REMEMBER_SYNC),
            soundRows(live = true, syncAvailable = true, amplifier = false),
        )
    }

    @Test
    fun `a film has a volume button of its own`() {
        val rows = soundRows(live = false, syncAvailable = true, amplifier = false)
        assertEquals(listOf(SoundRow.SYNC, SoundRow.REMEMBER_SYNC), rows)
    }

    @Test
    fun `where the sound cannot be shifted a line says so and no dead row is shown`() {
        val rows = soundRows(live = true, syncAvailable = false, amplifier = false)
        assertEquals(listOf(SoundRow.VOLUME, SoundRow.NO_SYNC_NOTE), rows)
    }

    @Test
    fun `with an amplifier connected Dolby can be sent to it from here`() {
        assertEquals(SoundRow.DIRECT, soundRows(live = true, syncAvailable = true, amplifier = true).last())
    }
}
