package tv.own.owntv.features.mobile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.vod.PhoneShade
import tv.own.owntv.features.title.Shade
import tv.own.owntv.ui.theme.StagePalette

/** The words on the picture of a film are clear in both themes whatever it is, and the veil is even. */
class PhoneShadeTest {
    private val pictures = listOf(Color.White, Color.Black)

    private fun least(words: Color, page: Color, shade: Shade): Float = pictures.minOf { picture ->
        val ground = page.copy(alpha = shade.at(0.5f, 0.5f)).compositeOver(picture).luminance() + LIFT
        val ink = words.luminance() + LIFT
        maxOf(ground, ink) / minOf(ground, ink)
    }

    @Test
    fun `the veil is the same all over`() {
        for (shade in listOf(PhoneShade.Wide, PhoneShade.Tall)) {
            val all = listOf(0f, 0.3f, 1f).flatMap { x -> listOf(0f, 0.7f, 1f).map { y -> shade.at(x, y) } }
            all.forEach { assertEquals(all.first(), it, 0.001f) }
        }
    }

    @Test
    fun `words are clear on it`() {
        for (palette in listOf(StagePalette.Dark, StagePalette.Light)) {
            val name = least(palette.text, palette.page, PhoneShade.Tall)
            val small = least(palette.body, palette.page, PhoneShade.Wide)
            assertTrue("name $name, small $small", name >= CLEAR && small >= CLEAR)
        }
    }

    private companion object {
        const val LIFT = 0.05f
        const val CLEAR = 4.5f
    }
}
