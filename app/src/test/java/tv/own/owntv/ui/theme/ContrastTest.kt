package tv.own.owntv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.theme.colours
import tv.own.owntv.ui.stage.LightFocusFill
import tv.own.owntv.ui.stage.SheetFocusFill
import tv.own.owntv.ui.stage.focusBarFill
import tv.own.owntv.ui.stage.hostRing
import tv.own.owntv.ui.stage.onFocusBar
import tv.own.owntv.ui.stage.usualFrame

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
    fun `the chosen button is told from the page and from the buttons beside it`() {
        val dark = listOf(StagePalette.Dark, StagePalette.Oled) + grounds.map { StagePalette.coloured(it) }
        (dark + StagePalette.Light).forEach { palette ->
            val bar = focusBarFill(palette)
            listOf(palette.page, palette.glassOff).forEach { ground ->
                listOf(ground, palette.controlFill.compositeOver(ground), palette.segmentOn.compositeOver(ground)).forEach {
                    reads("bar", bar, it, PLATE_CONTRAST)
                }
            }
            val on = palette.onFocusBar()
            listOf(on.text, on.itemText, on.body, on.muted, on.fxText, on.fxLine).forEach {
                reads("words", it, bar, TEXT_CONTRAST)
            }
        }
    }

    @Test
    fun `a frame of a chosen width alone shows on the bar and on the page`() {
        listOf(StagePalette.Dark, StagePalette.Light).forEach { palette ->
            reads("frame", usualFrame(palette.text, focusBarFill(palette)), focusBarFill(palette), PLATE_CONTRAST)
        }
        reads("frame", usualFrame(Color.Black, LightFocusFill), StagePalette.Light.page, PLATE_CONTRAST)
    }

    @Test
    fun `a row lit for its own button is framed on a light page by what shows there`() = accents.forEach { accent ->
        reads("row", checkNotNull(hostRing(accent, StagePalette.Light)), StagePalette.Light.page, PLATE_CONTRAST)
    }

    @Test
    fun `the name of the channel on air reads on the lit row of the player's list`() = accents.forEach { accent ->
        listOf(SheetFocusFill, LightFocusFill).forEach { bar ->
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
    fun `a colour that reads is left as it is`() {
        val amber = Color(0xFFFFB95C)
        assertEquals(amber, amber.legibleOn(Color.Black))
        assertEquals(Color(0xFF121212), Color(0xFF121212).onFocusBar(SheetFocusFill))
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
