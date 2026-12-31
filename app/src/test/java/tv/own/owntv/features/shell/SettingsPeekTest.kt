package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.more.ExtraLine
import tv.own.owntv.features.more.SEARCH_LINE
import tv.own.owntv.features.more.SettingsLines
import tv.own.owntv.features.more.extraOfLine
import tv.own.owntv.features.more.groupOfLine
import tv.own.owntv.features.more.lineOfGroup
import tv.own.owntv.features.more.lineOpens
import tv.own.owntv.features.more.startOfLine
import tv.own.owntv.features.shell.components.PEEK_REST_MS
import tv.own.owntv.features.shell.components.SettingsGroup
import tv.own.owntv.features.shell.components.SettingsStart

/** The lines of the settings list: what each opens, and when it is shown beside the list. */
class SettingsPeekTest {
    @Test
    fun `a line of the list opens its own page`() {
        assertEquals(1 + SettingsGroup.entries.size + ExtraLine.entries.size, SettingsLines.size)
        assertEquals(SettingsStart(null, true), startOfLine(SEARCH_LINE))
        SettingsGroup.entries.forEach {
            val line = lineOfGroup(it.ordinal)
            assertEquals(it.ordinal, groupOfLine(line))
            assertEquals(SettingsStart(it.ordinal, false), startOfLine(line))
            assertEquals(it.shortRes, SettingsLines[line].title)
        }
        val extras = SettingsLines.indices.filter { extraOfLine(it) != null }
        assertEquals(ExtraLine.entries, extras.map { extraOfLine(it) })
        extras.forEach { assertNull(startOfLine(it)) }
        assertEquals(listOf(ExtraLine.PROFILE, ExtraLine.EXIT), extras.filterNot(::lineOpens).map { extraOfLine(it) })
    }

    @Test
    fun `a held key shows no rows on its way`() {
        val fastestRepeatOfARemote = 110L
        assertTrue(PEEK_REST_MS > fastestRepeatOfARemote)
    }
}
