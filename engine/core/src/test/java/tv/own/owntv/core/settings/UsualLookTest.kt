package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.SettingsRepository.Keys

/** After crashes at the start every choice of the look goes back, and nothing else does. */
class UsualLookTest {
    /** Something else than the usual value, for every key of the look. */
    private val others: Map<Preferences.Key<*>, Any> = buildMap {
        put(Keys.FOCUS_HIGHLIGHT, "#FF8800")
        put(Keys.FOCUS_HIGHLIGHT_WIDTH, 1)
        put(Keys.THEME_MODE, "LIGHT")
        put(Keys.ACCENT, "TEAL")
        put(Keys.ACCENT_CUSTOM, "#52DBC8")
        put(Keys.UI_ZOOM_PCT, 120)
        put(Keys.FONT_SIZE_PCT, 130)
        put(Keys.POPUP_FONT_SIZE_PCT, 130)
        put(Keys.POPUP_SIZE_PCT, 130)
        put(Keys.MAIN_FONT_FAMILY, "SYSTEM_SANS")
        put(Keys.POPUP_FONT_FAMILY, "SYSTEM_SANS")
        put(Keys.BG_IMAGE_PATH, "/data/picture.jpg")
        put(Keys.BG_STYLE, "PICTURE")
        put(Keys.BG_LOOK, "DARK")
        put(Keys.BG_DIM, 70)
        put(Keys.BG_BLUR, 20)
        put(Keys.BG_ACCENT_LIGHT, true)
        put(Keys.GLASS_SCOPE, 0)
        put(Keys.GLASS_ALPHA, 80)
        put(Keys.AMBIENT_GLOW_ENABLED, true)
        put(Keys.AMBIENT_GLOW_PULSE, false)
        put(Keys.FESTIVE, true)
        put(Keys.ANIMATION_LEVEL, "OFF")
        put(Keys.LIST_LOGO_SCALE, 130)
        put(Keys.DESIGN, "DRM")
        put(Keys.NAV_STYLE, "FLOATING")
        put(Keys.NAV_SIZE, "WIDE")
        put(Keys.NAV_LENGTH, "FULL")
        put(Keys.NAV_WIDEN, "OFF")
    }

    @Test
    fun `each choice goes back by itself and is told before it goes`() {
        assertEquals("a value for every key", UsualLook.values.keys, others.keys)
        for ((key, other) in others) {
            val prefs = stored(mapOf(Pair(key, other)))
            assertEquals(key.name, mapOf(key.name to other), UsualLook.chosen(prefs))
            UsualLook.putBack(prefs)
            assertEquals(key.name, UsualLook.values[key], prefs.byName()[key.name])
            assertTrue(key.name, UsualLook.chosen(prefs).isEmpty())
        }
    }

    @Test
    fun `the usual look stays as it is, with nothing to tell`() {
        assertTrue(UsualLook.chosen(mutablePreferencesOf()).isEmpty())
        for ((key, usual) in UsualLook.values) {
            if (usual == null) continue
            assertTrue(key.name, UsualLook.chosen(stored(mapOf(Pair(key, usual)))).isEmpty())
        }
    }

    @Test
    fun `a number of another type goes back too`() {
        val prefs = mutablePreferencesOf(longPreferencesKey("focus_highlight_width") to 4L)
        assertEquals(mapOf("focus_highlight_width" to 4L), UsualLook.chosen(prefs))
        UsualLook.putBack(prefs)
        assertEquals(2, prefs[Keys.FOCUS_HIGHLIGHT_WIDTH])
    }

    @Test
    fun `profiles, playlists, codes and the player stay`() {
        val own = buildMap<Preferences.Key<*>, Any> {
            put(Keys.ACTIVE_PROFILE, 3L)
            put(Keys.DEFAULT_SOURCE, 7L)
            put(Keys.ADULT_LOCK, true)
            put(Keys.ADULT_PIN, "hash")
            put(Keys.HIDDEN_SOURCES, "{}")
            put(Keys.TRUSTED_SOURCES, "{}")
            put(Keys.NAV_MENU_HIDDEN, setOf("MOVIES"))
            put(Keys.PLAYER_CLOCK, true)
        }
        val prefs = stored(own + Pair(Keys.FOCUS_HIGHLIGHT_WIDTH, 1))
        UsualLook.putBack(prefs)
        assertEquals(own.mapKeys { it.key.name } + (Keys.FOCUS_HIGHLIGHT_WIDTH.name to 2), prefs.byName())
        assertNull(prefs[Keys.FOCUS_HIGHLIGHT])
    }

    @Suppress("UNCHECKED_CAST")
    private fun stored(values: Map<Preferences.Key<*>, Any>) = mutablePreferencesOf().apply {
        for ((key, value) in values) set(key as Preferences.Key<Any>, value)
    }

    private fun Preferences.byName(): Map<String, Any> = asMap().entries.associate { it.key.name to it.value }
}
