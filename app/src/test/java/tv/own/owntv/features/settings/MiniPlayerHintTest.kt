package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.R

class MiniPlayerHintTest {
    @Test
    fun `a mini player that is on is not called off`() {
        assertNull(miniPlayerHint(on = true))
    }

    @Test
    fun `one that is off says what that means`() {
        assertEquals(R.string.settings_mini_player_off_hint, miniPlayerHint(on = false))
    }
}
