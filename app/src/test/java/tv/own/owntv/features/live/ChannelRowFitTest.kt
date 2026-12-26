package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelRowFitTest {
    @Test
    fun theUsualRowStaysAsDesigned() {
        assertEquals(92f, ChannelRowFit.height(92, 26, 20, 1f), 0f)
        assertEquals(84f, ChannelRowFit.height(84, 25, 19, 1f), 0f)
    }

    @Test
    fun largeTypeMakesTheRowTaller() {
        for (fontScale in listOf(1.3f, 1.5f, 2f)) {
            val height = ChannelRowFit.height(92, 26, 20, fontScale)
            assertTrue(height >= ChannelRowFit.needed(26, 20, 1f, fontScale))
        }
    }

    @Test
    fun aSetHeightNeverGetsMoreThanItHolds() {
        for (height in listOf(30f, 50f, 70f, 92f, 140f)) {
            for (fontScale in listOf(1f, 1.3f, 2f)) {
                val fit = ChannelRowFit.fit(height, 26, 20, (height / 92f).coerceIn(0.45f, 1.2f), fontScale)
                if (fit.programme) assertTrue(ChannelRowFit.needed(26, 20, fit.scale, fontScale) <= height)
            }
        }
    }

    @Test
    fun theArchiveTagTakesOnlyTheRoomTheRowsEndLacks() {
        // Beside the open categories a row leaves 176 for the name: it keeps most of it.
        val room = ChannelRowFit.archiveRoom("Архив 7", clock = true, taken = 86, fontScale = 1f)
        assertTrue(room in 1..40)
        val nearer = ChannelRowFit.archiveRoom("Архив 7", clock = true, taken = 28, fontScale = 1f)
        assertEquals(room + 58, nearer)
        assertEquals(0, ChannelRowFit.archiveRoom("7", clock = true, taken = 86, fontScale = 1f))
    }

    @Test
    fun aLongArchiveWordNeverTakesTheNameAway() {
        val room = ChannelRowFit.archiveRoom("Programação retroativa 14", clock = true, taken = 86, fontScale = 2f)
        assertEquals(120, room)
    }

    @Test
    fun aWordThatWouldLieOverTheNameLeavesOnlyTheDays() {
        assertEquals(false, ChannelRowFit.tagTooLong("Архив 7", 1f))
        assertEquals(false, ChannelRowFit.tagTooLong("Catch-up 3", 1f))
        assertEquals(true, ChannelRowFit.tagTooLong("Programação retroativa 14", 1f))
        assertEquals(true, ChannelRowFit.tagTooLong("مشاهدة البث الفائت 3", 1f))
    }

    @Test
    fun theProgrammeGoesBeforeTheNameIsRunInto() {
        assertEquals(false, ChannelRowFit.fit(50f, 26, 20, 0.54f, 1f).programme)
        assertEquals(ChannelRowFit.Fit(1f, programme = true), ChannelRowFit.fit(92f, 26, 20, 1f, 1f))
    }
}
