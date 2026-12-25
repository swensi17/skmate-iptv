package tv.own.owntv.player

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.player.EnginePreference

class DirectAudioTest {

    @Test
    fun `an output that takes nothing leaves the sound decoded`() = assertNull(DirectAudio.vlcDevice { false })

    @Test
    fun `only the formats the output takes go undecoded`() {
        // The numbers Android gives AC3, E-AC3 and DTS are 5, 6 and 7; libVLC reads them as bits.
        assertEquals("encoded:32", DirectAudio.vlcDevice { it == MimeTypes.AUDIO_AC3 })
        assertEquals(
            "encoded:224",
            DirectAudio.vlcDevice { it in setOf(MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_DTS) },
        )
    }

    @Test
    fun `a film starts on the player that can send it undecoded`() {
        assertEquals(EnginePreference.EXO_FIRST, FilmEngine.forSound(EnginePreference.MPV_FIRST, direct = true))
        assertEquals(EnginePreference.MPV_FIRST, FilmEngine.forSound(EnginePreference.MPV_FIRST, direct = false))
        assertEquals(EnginePreference.MPV_ONLY, FilmEngine.forSound(EnginePreference.MPV_ONLY, direct = true))
    }
}
