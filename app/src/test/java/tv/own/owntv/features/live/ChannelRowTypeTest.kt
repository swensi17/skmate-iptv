package tv.own.owntv.features.live

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.theme.ChannelViewPrefs

class ChannelRowTypeTest {
    @Test
    fun theLinesTradeSizesAndNothingElse() {
        val usual = channelRowType(programmeFirst = false, withProgramme = true)
        val swapped = channelRowType(programmeFirst = true, withProgramme = true)
        assertTrue(usual.name > usual.programme)
        assertEquals(usual.name to usual.nameWeight, swapped.programme to swapped.programmeWeight)
        assertEquals(usual.programme to usual.programmeWeight, swapped.name to swapped.nameWeight)
    }

    @Test
    fun aChannelWithNoProgrammeStaysLarge() {
        assertEquals(channelRowType(false, withProgramme = false), channelRowType(true, withProgramme = false))
    }

    @Test
    fun theChosenNumberOfChannelsIsOneForBothViews() {
        assertEquals(0, chosenRows(ChannelViewPrefs.LIST, 0))
        assertEquals(7, chosenRows(ChannelViewPrefs.LIST, 7))
        assertEquals(10, chosenRows(ChannelViewPrefs.COMPACT, 0))
        assertEquals(15, chosenRows(ChannelViewPrefs.COMPACT, 15))
        assertEquals(0, chosenRows(ChannelViewPrefs.TILES, 7))
    }

    /** The list over the player had sizes of its own, and the viewer's choice reached the channels screen only. */
    @Test
    fun bothListsTakeTheirRowsFromOnePlace() {
        val main = File("src/main/java/tv/own/owntv/features")
        val lists = listOf("live/LiveScreen.kt" to "live/LiveStage.kt", "shell/components/TvBoxChannelPanel.kt" to null)
        lists.forEach { (list, row) ->
            assertTrue(list, "chosenRowHeight(" in File(main, list).readText())
            val rowCode = File(main, row ?: list).readText()
            assertTrue(list, "channelRowType(" in rowCode && "channelRowScale(" in rowCode)
        }
    }
}
