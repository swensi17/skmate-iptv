package tv.own.owntv.core.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class LanguageFilesTest {
    private val files = SupportedLocales.all.filter { it.packaged }.map { it.resourceQualifier } - setOf("en", "en-rGB", "ru")

    private fun choose(vararg tags: String) = found(*tags)?.second

    private fun found(vararg tags: String) = LanguageFiles.choose(tags.map(Locale::forLanguageTag), files)

    @Test
    fun everyLanguageOfThePickerHasItsFileUnlessItIsInside() {
        SupportedLocales.all.filter { it.packaged }.forEach {
            val inside = it.languageTag.substringBefore('-') in setOf("en", "ru")
            assertEquals(it.languageTag, it.resourceQualifier.takeUnless { inside }, choose(it.languageTag))
        }
    }

    @Test
    fun aRegionWithoutAFileTakesTheNearest() {
        assertEquals("zh-rTW", choose("zh-HK"))
        assertEquals("zh-rTW", choose("zh-Hant-SG"))
        assertEquals("zh-rCN", choose("zh-SG"))
        assertEquals("pt-rPT", choose("pt-AO"))
        assertEquals("pt", choose("pt-BR"))
        assertEquals("es-rUS", choose("es-MX"))
        assertEquals("es", choose("es-ES"))
        assertEquals("de", choose("de-AT"))
        assertEquals("nb", choose("nb-NO"))
    }

    @Test
    fun theFirstLanguageTheAppSpeaksIsTaken() {
        assertEquals("de", choose("uk-UA", "de-DE", "ru-RU"))
        assertNull(choose("uk-UA", "ru-RU", "de-DE"))
        assertNull(choose("ru", "de-DE"))
        assertNull(choose("en-GB", "de-DE"))
        assertNull(choose("uk-UA"))
    }

    @Test
    fun theLanguageOfTheTextsIsTheOneChosen() {
        assertEquals(Locale.forLanguageTag("de-DE"), found("uk-UA", "de-DE", "ru-RU")?.first)
        assertEquals(Locale.forLanguageTag("ar"), found("ar", "en-US")?.first)
    }

    @Test
    fun textsAreFoundByNameAndPluralsByForm() {
        val texts = LanguageTexts(listOf("a", "days#few", "days#other", "z"), listOf("А", "дня", "дней", null))
        assertEquals("А", texts.text("a"))
        assertNull(texts.text("z"))
        assertNull(texts.text("days"))
        assertEquals("дня", texts.plural("days", "few"))
        assertEquals("дней", texts.plural("days", "many"))
        assertNull(texts.plural("a", "one"))
    }
}
