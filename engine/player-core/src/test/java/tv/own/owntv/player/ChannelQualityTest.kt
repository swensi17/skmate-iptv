package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelQualityTest {

    private val kept = mutableMapOf<String, Int>()

    /** A new one each time, as after a restart of the app. */
    private fun quality() = ChannelQuality({ kept[it] ?: 0 }) { key, height ->
        if (height == null) kept.remove(key) else kept[key] = height
    }

    @Test
    fun `a channel opens at the height chosen for it, the others do not`() {
        quality().remember("one", 720)
        assertEquals(720, quality().of("one"))
        assertNull(quality().of("two"))
    }

    @Test
    fun `Auto forgets the choice`() {
        quality().remember("one", 720)
        quality().remember("one", null)
        assertNull(quality().of("one"))
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `an address is not stored as it is`() {
        quality().remember("http://host/live/login/password/1.m3u8", 1080)
        assertFalse(kept.keys.any { "password" in it || "host" in it })
    }
}
