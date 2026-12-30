package tv.own.owntv.core.kino

import org.junit.Assert.assertEquals
import org.junit.Test

/** The short name of a clip: without pictures, the channel and what every title ends with. */
class ClipTitleTest {
    private fun check(raw: String, name: String, channel: String = "") = assertEquals(name, ClipTitle.of(raw, channel))

    @Test
    fun `an episode keeps its show and its number`() {
        check(
            "240 минут лучших миссий Черепашек-ниндзя 💥 Часть 3 | TMNT (2012) | Nickelodeon Cyrillic",
            "240 минут лучших миссий Черепашек-ниндзя, часть 3",
        )
        check("Следопыт | 2 сезон | 30 серия | Везунчик", "Следопыт, 2 сезон, 30 серия. Везунчик")
        check(
            "Милиционер расследует серию убийств в Ленинграде 1947-го | ГРАЧИ | серии 1-4 | Криминал, детектив",
            "ГРАЧИ, серии 1-4",
        )
        check(
            "Маша и Медведь 💥 НОВАЯ СЕРИЯ 2026💥 Принц и нищий 🐈🐷🏨 (Серия 186) Masha and the Bear",
            "Маша и Медведь. Принц и нищий, серия 186", "Маша и Медведь",
        )
    }

    @Test
    fun `what says nothing is left out`() {
        check(
            "Опасный Генри | 1 час самых странных моментов Швоза 😆 | Опасный Генри | Nickelodeon Cyrillic",
            "Опасный Генри. 1 час самых странных моментов Швоза",
        )
        check("Умка 🎄 НОВЫЙ ГОД 🎄 Союзмультфильм 2026", "Умка. НОВЫЙ ГОД")
        check(
            "Время приключений: Дальние земли | Настоящее магическое представление",
            "Время приключений: Дальние земли. Настоящее магическое представление",
        )
        check("Heliograph - Moonlight (Lyrics)", "Heliograph - Moonlight")
        check("iPhone 13 vs mini vs Pro | БОЛЬШОЙ ОБЗОР", "iPhone 13 vs mini vs Pro. БОЛЬШОЙ ОБЗОР")
    }

    @Test
    fun `a name of nothing else stays whole`() {
        check("Как хранить фотографии ВЕЧНО?", "Как хранить фотографии ВЕЧНО?")
        check("🔥🔥🔥", "🔥🔥🔥")
        check("Мультики для детей", "Мультики для детей")
    }
}
