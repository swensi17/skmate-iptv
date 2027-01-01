package tv.own.owntv.core.backup

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class PhonePrefsTest {
    @Test
    fun `each value comes back as what it was`() {
        val values = mapOf("on" to true, "n" to 3, "long" to 5L, "f" to 1.5f, "s" to "a,b", "set" to setOf("x", "y"))
        assertEquals(values, decodePrefs(JSONObject(encodePrefs(values).toString())))
    }

    @Test
    fun `what cannot be read is left out`() {
        assertEquals(emptyMap<String, Any>(), decodePrefs(JSONObject("""{"a":1,"b":{"t":"i","v":"x"},"c":{"t":"?","v":"1"}}""")))
    }

    @Test
    fun `what a profile chose follows it to its place on this device`() {
        val stored = mapOf("speed" to "FAST", "speed@1" to "SLOW", "speed@2" to "NORMAL", "speed@7" to "FAST")
        val here = withProfiles(stored, mapOf(1L to 2L, 2L to 1L))
        assertEquals(mapOf("speed" to "FAST", "speed@2" to "SLOW", "speed@1" to "NORMAL"), here)
    }

    @Test
    fun `an older copy speaks for every profile, a newer one only for its own`() {
        val here = setOf("speed", "speed@1", "hide@1")
        assertEquals(listOf("speed@1"), ownedBefore(mapOf("speed" to "SLOW"), here))
        assertEquals(emptyList<String>(), ownedBefore(mapOf("speed" to "SLOW", "speed@1" to "FAST"), here))
    }

    @Test
    fun `a key says whose it is`() {
        assertEquals(12L, ProfilePrefs.profileOf(ProfilePrefs.keyOf("UP_DOWN_LEFT", 12L)))
        assertEquals("UP_DOWN_LEFT", ProfilePrefs.nameOf("UP_DOWN_LEFT@12"))
        assertEquals(null, ProfilePrefs.profileOf("UP_DOWN_LEFT"))
    }
}
