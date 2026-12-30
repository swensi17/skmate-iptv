package tv.own.owntv.core.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What goes after a clip of a channel, by the titles alone. */
class ClipSeriesTest {
    private fun beside(all: List<String>, name: String, step: Int = 1): Pair<String, ClipLink>? =
        ClipSeries(all.map { ClipName(it, isSong = "Lyrics" in it) }).beside(all.indexOf(name), step)?.let { all[it.at] to it.link }

    private val films = listOf(
        "Следопыт | 2 сезон | 2 серия | Везунчик", "Мент | 5 сезон | 3 серия | Трудоголик",
        "Следопыт | 2 сезон | 1 серия | Лотосы", "48 часов | 2 серия | Чужое сердце", "Мент | 5 сезон | 2 серия | Ад",
        "Следопыт | 1 сезон | 2 серия | Конец", "48 часов | 1 серия | Ничего личного",
        "Следопыт | 1 сезон | 1 серия | Начало", "Мотив | 2 серия | Задохнуться",
    )

    @Test
    fun `the next episode of the same series, though the new ones stand first`() {
        assertEquals(films[5] to ClipLink.EPISODE, beside(films, films[7]))
        assertEquals(films[1] to ClipLink.EPISODE, beside(films, films[4]))
        assertEquals(films[3] to ClipLink.EPISODE, beside(films, films[6]))
        assertEquals(films[6] to ClipLink.EPISODE, beside(films, films[3], -1))
    }

    @Test
    fun `the next season after the last episode, and nothing seen after the last season`() {
        assertEquals(films[2] to ClipLink.EPISODE, beside(films, films[5]))
        assertEquals(films[1] to ClipLink.LIST, beside(films, films[0]))
    }

    @Test
    fun `parts, numbers and several episodes in one`() {
        val all = listOf(
            "Казахстан на Амароке. Часть 2 | Глазами", "ГРАЧИ | серии 5-8 | Детектив",
            "Казахстан на Амароке. Часть 1 | Глазами", "ГРАЧИ | серии 1-4 | Детектив",
            "Китайский Android | Droider Show #473", "Redmi Note 8 | Droider Show #472", "Лучшее в КВН. Часть 2",
        )
        assertEquals(all[0] to ClipLink.PART, beside(all, all[2]))
        assertEquals(all[1] to ClipLink.EPISODE, beside(all, all[3]))
        assertEquals(all[4] to ClipLink.EPISODE, beside(all, all[5]))
        assertNull(clipNumber("КАК ЖИТЬ В 2026 ГОДУ"))
        val several = clipNumber("Смешарики. Сборник с 11 по 15 серии")!!
        assertEquals(Triple(ClipNumber.Kind.EPISODE, 11, 15), Triple(several.kind, several.from, several.to))
    }

    @Test
    fun `without a number the same show, then the order of the list, and no trailers`() {
        val all = listOf(
            "Черепашки-ниндзя | Лучшие миссии", "Губка Боб | 60 минут", "Черепашки-ниндзя | Трейлер", "Аватар в городе",
            "30 минут Черепашек-ниндзя в Нью-Йорке", "Губка Боб | Друзья", "Черепашки-ниндзя | Шреддер", "Опасный Генри",
            "Братство | Черепашки-ниндзя", "Губка Боб | Под водой", "Губка Боб | В космосе", "Мой дом", "Аватар и дракон",
        )
        assertEquals(all[4] to ClipLink.SHOW, beside(all, all[0]))
        assertEquals(all[9] to ClipLink.SHOW, beside(all, all[5]))
        assertEquals(all[8] to ClipLink.LIST, beside(all, all[7]))
        assertNull(beside(all, all.last()))
    }

    @Test
    fun `songs go one after another`() {
        val all = listOf("Dua Lipa - A", "Coldplay - B", "Dua Lipa - C", "Dua Lipa - D", "Dua Lipa - E", "X - F", "Y - G", "Z - H")
            .map { "$it (Lyrics)" }
        assertEquals(all[1] to ClipLink.LIST, beside(all, all[0]))
    }

    @Test(timeout = 20_000)
    fun `a channel of five thousand clips`() {
        val all = List(5_000) { "Передача ${it % 40} про море | Случай $it${'x'}" } + "Следопыт | 1 сезон | 2 серия"
        val series = ClipSeries((listOf("Следопыт | 1 сезон | 1 серия") + all).map { ClipName(it) })
        assertEquals(ClipBeside(5_001, ClipLink.EPISODE), series.beside(0, 1))
        for (at in 1..60) assertEquals(true, series.beside(at, 1) != null)
    }
}
