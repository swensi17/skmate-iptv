package tv.own.owntv.features.shell.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The other names "Recently watched" is found by in the settings search. */
class SettingsSearchWordsTest {
    private val words = "недавние недавно просмотренные история просмотров каналы"

    @Test
    fun `a word is found from its beginning`() {
        assertTrue(searchWordStarts(words, "недавние"))
        assertTrue(searchWordStarts(words, "истор"))
        assertTrue(searchWordStarts(words, "история просмотров"))
    }

    @Test
    fun `not from its middle, by one letter or by another word`() {
        assertFalse(searchWordStarts(words, "тория"))
        assertFalse(searchWordStarts(words, "и"))
        assertFalse(searchWordStarts(words, "звук"))
    }
}
