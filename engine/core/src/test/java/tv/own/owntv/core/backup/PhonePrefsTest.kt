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
}
