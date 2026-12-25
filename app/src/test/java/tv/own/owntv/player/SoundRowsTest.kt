package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundRowsTest {

    @Test
    fun `a channel has its volume and the sync`() {
        assertEquals(
            listOf(SoundRow.VOLUME, SoundRow.SYNC, SoundRow.REMEMBER_SYNC),
            soundRows(live = true, syncAvailable = true),
        )
    }

    @Test
    fun `a film has a volume button of its own`() {
        assertEquals(listOf(SoundRow.SYNC, SoundRow.REMEMBER_SYNC), soundRows(live = false, syncAvailable = true))
    }

    @Test
    fun `where the sound cannot be shifted a line says so and no dead row is shown`() {
        assertEquals(listOf(SoundRow.VOLUME, SoundRow.NO_SYNC_NOTE), soundRows(live = true, syncAvailable = false))
    }
}
