package tv.own.owntv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.theme.colours

/** Words over a picture read whatever the picture is, in every theme. */
class PictureVeilTest {
    private val palettes = listOf(StagePalette.Dark, StagePalette.Oled, StagePalette.Light) +
        ThemeMode.entries.mapNotNull { it.colours }.map { StagePalette.coloured(it) }

    @Test
    fun `words read on a white picture and on a black one`() = palettes.forEach { theme ->
        for (ink in listOf(theme.text, theme.body, theme.muted)) {
            val veil = veilOver(theme.page, ink, 0.6f)
            for (picture in listOf(Color.White, Color.Black, Color(0xFF888888))) {
                val ratio = contrast(ink, veil.compositeOver(picture))
                assertTrue("$ink on $picture under $veil is $ratio", ratio >= TEXT_CONTRAST)
            }
        }
    }

    @Test
    fun `the picture is still seen and the veil is never thinner than asked`() = palettes.forEach { theme ->
        val veil = veilOver(theme.page, theme.body, 0.72f)
        assertTrue("$veil", veil.alpha in 0.715f..0.85f)
    }

    @Test
    fun `the next film takes the veil that is ready`() {
        var worked = 0
        val veils = Veils { page, ink, least -> veilOver(page, ink, least).also { worked++ } }
        val seen = List(FILMS) { palettes.map { veils.of(it.page, it.body, 0.72f) } }
        assertEquals(palettes.distinctBy { it.page to it.body }.size, worked)
        assertEquals(palettes.map { veilOver(it.page, it.body, 0.72f) }, seen.last())
    }

    @Test
    fun `an accent is made to read under the veil`() {
        val theme = StagePalette.Dark
        val ground = worstUnder(veilOver(theme.page, theme.body, 0.6f), theme.body)
        assertTrue(contrast(SkMateBlue.legibleOn(ground), ground) >= TEXT_CONTRAST)
        assertEquals(theme.text, theme.text.legibleOn(ground))
    }

    private companion object {
        const val FILMS = 5
    }
}
