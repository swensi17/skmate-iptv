package tv.own.owntv.features.title

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.theme.colours
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.TEXT_CONTRAST
import tv.own.owntv.ui.theme.contrast
import tv.own.owntv.ui.theme.veilOver

/** The picture of a title goes into the page without a line, words on it read, and its end is clear. */
class SoftShadeTest {
    private val palettes = listOf(StagePalette.Dark, StagePalette.Oled, StagePalette.Light) +
        ThemeMode.entries.mapNotNull { it.colours }.map { StagePalette.coloured(it) }

    private fun StagePalette.shade(shade: Shade) =
        SoftShade(shade, page, veilOver(page, body, LEAST_DENSE).alpha, isRtl = false)

    private fun reads(theme: StagePalette, shade: Shade, x: Float, y: Float) {
        val veil = theme.page.copy(alpha = theme.shade(shade).at(x, y))
        for (picture in listOf(Color.White, Color.Black)) {
            val ground = veil.compositeOver(picture)
            val ratio = minOf(contrast(theme.text, ground), contrast(theme.body, ground))
            assertTrue("$shade at $x,$y on $picture is $ratio", ratio >= TEXT_CONTRAST)
        }
    }

    @Test
    fun `words read where they lie`() = palettes.forEach { theme ->
        for (row in 0..ROWS) {
            val y = row / ROWS.toFloat()
            for (x in listOf(0f, 0.2f, 0.4f, 0.69f)) {
                reads(theme, Shade.Film, x, y)
            }
            for (x in listOf(0f, 0.5f, 1f)) {
                reads(theme, Shade.Wide, x, y)
                reads(theme, Shade.Tall, x, y)
            }
        }
    }

    @Test
    fun `its edges are the page`() = palettes.forEach { theme ->
        for (at in listOf(0f, 0.5f, 1f)) {
            for (shade in Shade.entries - Shade.Tall) near(1f, theme.shade(shade).at(0f, at))
            for (shade in Shade.entries - Shade.Side) near(1f, theme.shade(shade).at(at, 1f))
        }
    }

    @Test
    fun `its end is clear`() = palettes.forEach { theme ->
        near(0.1f, theme.shade(Shade.Film).at(1f, 0f))
        near(0.1f, theme.shade(Shade.Film).at(0.95f, 0.5f))
        near(0f, theme.shade(Shade.Side).at(0.5f, 0.5f))
    }

    @Test
    fun `behind a show it is even, without a bright spot under the clock`() = palettes.forEach { theme ->
        val shade = theme.shade(Shade.Wide)
        for (x in listOf(0.5f, 0.75f, 1f)) for (y in listOf(0f, 0.3f, 0.5f)) near(shade.at(0.4f, 0f), shade.at(x, y))
    }

    private fun near(asked: Float, seen: Float) = assertEquals(asked, seen, 0.001f)

    private companion object {
        const val ROWS = 10
    }
}
