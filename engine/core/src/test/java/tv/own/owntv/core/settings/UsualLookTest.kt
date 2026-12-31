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
    private val others: Map<Preferences.Key<*>, Any> = mapOf(
        Keys.FOCUS_HIGHLIGHT to "#FF8800",
        Keys.FOCUS_HIGHLIGHT_WIDTH to 1,
        Keys.THEME_MODE to "LIGHT",
        Keys.ACCENT to "TEAL",
        Keys.ACCENT_CUSTOM to "#52DBC8",
        Keys.UI_ZOOM_PCT to 120,
        Keys.FONT_SIZE_PCT to 130,
        Keys.POPUP_FONT_SIZE_PCT to 130,
        Keys.POPUP_SIZE_PCT to 130,
        Keys.MAIN_FONT_FAMILY to "SYSTEM_SANS",
        Keys.POPUP_FONT_FAMILY to "SYSTEM_SANS",
        Keys.BG_IMAGE_PATH to "/data/picture.jpg",
        Keys.BG_STYLE to "PICTURE",
        Keys.BG_LOOK to "DARK",
        Keys.BG_DIM to 70,
        Keys.BG_BLUR to 20,
        Keys.BG_ACCENT_LIGHT to true,
        Keys.GLASS_SCOPE to 0,
        Keys.GLASS_ALPHA to 80,
        Keys.AMBIENT_GLOW_ENABLED to true,
        Keys.AMBIENT_GLOW_PULSE to false,
        Keys.FESTIVE to true,
        Keys.ANIMATION_LEVEL to "OFF",
        Keys.LIST_LOGO_SCALE to 130,
        Keys.DESIGN to "DRM",
        Keys.NAV_STYLE to "FLOATING",
        Keys.NAV_SIZE to "WIDE",
        Keys.NAV_LENGTH to "FULL",
        Keys.NAV_WIDEN to "OFF",
    )

    @Test
    fun `each choice goes back by itself and is told before it goes`() {
        assertEquals("a value for every key", UsualLook.values.keys, others.keys)
        for ((key, other) in others) {
            val prefs = stored(key to other)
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
            assertTrue(key.name, UsualLook.chosen(stored(key to usual)).isEmpty())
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
        val own = mapOf<Preferences.Key<*>, Any>(
            Keys.ACTIVE_PROFILE to 3L,
            Keys.DEFAULT_SOURCE to 7L,
            Keys.ADULT_LOCK to true,
            Keys.ADULT_PIN to "hash",
            Keys.HIDDEN_SOURCES to "{}",
            Keys.TRUSTED_SOURCES to "{}",
            Keys.NAV_MENU_HIDDEN to setOf("MOVIES"),
            Keys.PLAYER_CLOCK to true,
        )
        val prefs = stored(*own.entries.map { it.key to it.value }.toTypedArray(), Keys.FOCUS_HIGHLIGHT_WIDTH to 1)
        UsualLook.putBack(prefs)
        assertEquals(own.mapKeys { it.key.name } + (Keys.FOCUS_HIGHLIGHT_WIDTH.name to 2), prefs.byName())
        assertNull(prefs[Keys.FOCUS_HIGHLIGHT])
    }

    @Suppress("UNCHECKED_CAST")
    private fun stored(vararg values: Pair<Preferences.Key<*>, Any>) = mutablePreferencesOf().apply {
        for ((key, value) in values) set(key as Preferences.Key<Any>, value)
    }

    private fun Preferences.byName(): Map<String, Any> = asMap().entries.associate { it.key.name to it.value }
}
