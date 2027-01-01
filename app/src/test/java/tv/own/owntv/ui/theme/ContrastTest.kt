package tv.own.owntv.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.theme.colours
import tv.own.owntv.ui.stage.LightFocusFill
import tv.own.owntv.ui.stage.SheetFocusFill
import tv.own.owntv.ui.stage.focusGrounds
import tv.own.owntv.ui.stage.focusOutline

/** Every accent of the settings and of the Lite version, and the extremes of the palette, on every theme. */
class ContrastTest {
    private val presets = AccentColor.entries.flatMap { listOf(it.primary(true), it.primary(false)) }
    private val lite = listOf(
        0xFF0086FC, 0xFF6FB0FF, 0xFF52DBC8, 0xFF6FDB94, 0xFFB4EC72, 0xFFFFD75E, 0xFFFFB95C, 0xFFFF8A7A, 0xFFFF5A52,
        0xFFFF7EB6, 0xFFCBBEFF, 0xFFF2F0ED, 0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFF0000FF, 0xFF000080,
    ).map { Color(it) }
    private val accents = presets + lite
    private val grounds = ThemeMode.entries.mapNotNull { it.colours }

    private fun reads(what: String, ink: Color, ground: Color, least: Float) {
        val ratio = contrast(ink, ground)
        assertTrue("$what: $ink on $ground is $ratio", ratio >= least)
    }

    @Test
    fun `accent words read on the bar of a focused row`() = accents.forEach { accent ->
        listOf(SheetFocusFill, LightFocusFill).forEach { bar ->
            reads("accent", accent.onFocusBar(bar), bar, TEXT_CONTRAST)
            reads("live", accent.liveColour().legibleOn(bar), bar, TEXT_CONTRAST)
        }
    }

    @Test
    fun `the name of the channel on air reads on the lit row of the player's list`() = accents.forEach { accent ->
        listOf(SheetFocusFill, Color(0xFFDDE0E4)).forEach { bar ->
            reads("playing", accent.liveColour().legibleOn(bar), bar, TEXT_CONTRAST)
        }
    }

    @Test
    fun `words on a plate of the accent read`() = accents.forEach { accent ->
        val plate = accent.liveColour()
        reads("plate", plate.plateInk(), plate, PLATE_CONTRAST)
    }

    @Test
    fun `a bar's ink is worked out once for a colour`() {
        var asked = 0
        val ink = BarInk { colour, bar -> asked++; colour.legibleOn(bar) }
        repeat(100) { assertEquals(Color.White.legibleOn(Color.Gray), ink.of(Color.White, Color.Gray)) }
        assertEquals(1, asked)
        accents.forEach { ink.of(it, Color.Gray) }
        assertEquals(Color.White.legibleOn(Color.Gray), ink.of(Color.White, Color.Gray))
    }

    @Test
    fun `the frame of the focused item stands out on every theme`() {
        val palettes = listOf(StagePalette.Dark, StagePalette.Oled, StagePalette.Light) +
            grounds.map { StagePalette.coloured(it) }
        val own = grounds.map { Color(it.accent) }
        palettes.forEach { palette ->
            (accents + own).forEach { accent ->
                focusGrounds(palette).forEach { ground ->
                    reads("frame", focusOutline(accent, palette), ground, PLATE_CONTRAST)
                }
            }
        }
    }

    @Test
    fun `a colour that reads is left as it is`() {
        val amber = Color(0xFFFFB95C)
        assertEquals(amber, amber.legibleOn(Color.Black))
        assertEquals(Color(0xFF121212), Color(0xFF121212).onFocusBar(LightFocusFill))
        assertEquals("the usual blue tag keeps its white", Color.White, SkMateBlue.plateInk())
    }

    @Test
    fun `both text colours of a coloured theme read on its page and panels`() = grounds.forEach { theme ->
        val palette = StagePalette.coloured(theme)
        listOf(palette.page, palette.glassOff).forEach { ground ->
            listOf(palette.text, palette.itemText, palette.body, palette.muted, Color(theme.accent)).forEach {
                reads(theme.title, it, ground, TEXT_CONTRAST)
            }
            reads("${theme.title} dim", palette.dim, ground, PLATE_CONTRAST)
        }
    }

    @Test
    fun `a coloured theme brings its accent while the viewer has none of their own`() {
        val violet = grounds.first { it.title == "Violet" }
        assertEquals("#cbbeff", violet.accentFor(AccentColor.INK))
        assertEquals(null, violet.accentFor(AccentColor.AMBER))
    }

    @Test
    fun `greys keep their step on a coloured ground, and black swallows them`() {
        val page = Color(0xFF232629)
        val ground = Color(0xFF1A1428)
        assertEquals(ground, DarkGround.shifted(page, ground))
        assertEquals(page, DarkGround.shifted(page, null))
        assertEquals(Color.Black.copy(alpha = 0.5f), DarkGround.shifted(page.copy(alpha = 0.5f), Color.Black))
    }
}
