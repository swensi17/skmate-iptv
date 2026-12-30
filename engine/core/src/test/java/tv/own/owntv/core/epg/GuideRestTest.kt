package tv.own.owntv.core.epg

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideRestTest {
    private val url = "https://a.example/e.xml"
    private val hour = 3_600_000L
    private val note = GuideRest.note(url, setOf("one", "two"), now = 100 * hour)

    @Test
    fun `a guide without the channels rests for a day`() {
        assertTrue(GuideRest.isResting(note, url, setOf("two", "one"), now = 100 * hour))
        assertTrue(GuideRest.isResting(note, url, setOf("one", "two"), now = 123 * hour))
        assertFalse(GuideRest.isResting(note, url, setOf("one", "two"), now = 124 * hour))
    }

    @Test
    fun `other channels, another address or a moved clock ask again`() {
        assertFalse(GuideRest.isResting(note, url, setOf("one", "three"), now = 101 * hour))
        assertFalse(GuideRest.isResting(note, "https://b.example/e.xml", setOf("one", "two"), now = 101 * hour))
        assertFalse(GuideRest.isResting(note, url, setOf("one", "two"), now = 99 * hour))
        assertFalse(GuideRest.isResting(null, url, setOf("one", "two"), now = 101 * hour))
    }
}
