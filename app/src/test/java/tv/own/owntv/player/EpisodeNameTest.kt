package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeNameTest {
    private fun named(title: String?): String? =
        MediaMeta(title = title, subtitle = "Lights", seasonNumber = 1, episodeNumber = 2).episodeName()

    @Test
    fun `the show and the code are not the episode name`() {
        assertEquals("Harbour", named("Lights S01E02 - Harbour"))
        assertEquals("Harbour", named("Harbour"))
    }

    @Test
    fun `an entry named after its show has no name of its own`() {
        assertNull(named("Lights"))
        assertNull(named("Lights S01E02"))
        assertNull(named(null))
    }
}
