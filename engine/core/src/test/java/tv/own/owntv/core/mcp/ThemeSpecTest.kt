package tv.own.owntv.core.mcp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.ThemeMode

class ThemeSpecTest {
    private fun ok(json: String) = ThemeSpecs.parse(JSONObject(json)) as ThemeParse.Ok

    private fun refused(json: String) = (ThemeSpecs.parse(JSONObject(json)) as ThemeParse.Refused).errors

    @Test
    fun `reads a valid theme`() {
        val spec = ok("""{"mode":"oled","accent":"#52dbc8","focusWidth":4,"zoomPercent":100}""").spec
        assertEquals(ThemeMode.OLED, spec.mode)
        assertEquals("#52DBC8", spec.accent)
        assertEquals(4, spec.focusWidth)
        assertNull(spec.fontFamily)
    }

    @Test
    fun `one wrong value refuses the whole theme`() {
        val errors = refused("""{"mode":"DARK","zoomPercent":40,"accent":"red"}""")
        assertEquals(2, errors.size)
        assertTrue(errors.any { it.startsWith("zoomPercent") })
        assertTrue(errors.any { it.startsWith("accent") })
    }

    @Test
    fun `zoom below the safe floor is refused`() {
        assertTrue(refused("""{"zoomPercent":84}""").isNotEmpty())
        ok("""{"zoomPercent":85}""")
    }

    @Test
    fun `wrong types are refused`() {
        assertTrue(refused("""{"focusWidth":"4"}""").isNotEmpty())
        assertTrue(refused("""{"focusWidth":2.5}""").isNotEmpty())
        assertTrue(refused("""{"glass":"yes"}""").isNotEmpty())
        assertTrue(refused("""{"mode":5}""").isNotEmpty())
    }

    @Test
    fun `unknown fields are ignored and the logo cannot be reached`() {
        val parsed = ok("""{"logo":"none","appName":"x","accent":"BLUE"}""")
        assertEquals(setOf("logo", "appName"), parsed.ignored.toSet())
        assertEquals("BLUE", parsed.spec.accent)
        val keys = parsed.spec.toJson().keys().asSequence().toSet()
        assertEquals(setOf("accent"), keys)
    }

    @Test
    fun `an empty object is an empty spec`() {
        assertTrue(ok("{}").spec.isEmpty())
    }

    @Test
    fun `every preset is a valid theme that survives a round trip`() {
        assertTrue(ThemePresets.all.isNotEmpty())
        ThemePresets.all.forEach {
            val back = ThemeSpecs.parse(it.spec.toJson()) as ThemeParse.Ok
            assertEquals(it.id, it.spec, back.spec)
            assertTrue(it.id, it.spec.zoomPercent == null)
        }
    }

    @Test
    fun `focus colour may be empty to follow the accent`() {
        assertEquals("", ok("""{"focusColor":""}""").spec.focusColor)
        assertTrue(refused("""{"focusColor":"white"}""").isNotEmpty())
    }

    @Test
    fun `schema lists every field and forbids extras`() {
        val schema = ThemeSpecs.schema()
        assertEquals(false, schema.getBoolean("additionalProperties"))
        assertEquals(19, schema.getJSONObject("properties").length())
    }
}
