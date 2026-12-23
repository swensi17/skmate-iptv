package tv.own.owntv.ui.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextRoomTest {
    @Test fun nothingChangesAtTheDesignsOwnSizeOrBelow() {
        for (scale in listOf(0.6f, 0.85f, 1f)) {
            assertEquals(84f, TextRoom.height(84f, listOf(21f, 16f), scale), 0f)
            assertEquals(24f, TextRoom.height(24f, listOf(20f), scale), 0f)
            assertEquals(0f, TextRoom.extra(listOf(17f, 21f), scale), 0f)
        }
        assertEquals(1f, TextRoom.icon(1f), 0f)
    }

    @Test fun aBoxAlwaysHoldsItsLines() {
        val boxes = listOf(
            22f to listOf(15f), 24f to listOf(20f), 60f to listOf(22f), 84f to listOf(21f, 16f),
            96f to listOf(20f, 18f), 120f to listOf(14f, 28f, 14f), 138f to listOf(24f, 17f, 16f),
        )
        // 1.4 is the app's own largest size, 1.82 the same with Android's large font on top of it.
        for (scale in listOf(1.15f, 1.4f, 1.82f, 2f)) {
            for ((base, lines) in boxes) {
                val type = lines.sumOf { (maxOf(it, 16f) * 1.3f * scale).toDouble() }.toFloat()
                val room = TextRoom.height(base, lines, scale)
                assertTrue("$base at $scale", room >= type - 0.01f && room >= base)
            }
        }
    }

    @Test fun aRoomyBoxKeepsItsSize() {
        assertEquals(118f, TextRoom.height(118f, listOf(21f), 1.4f), 0f)
    }

    @Test fun growthIsWhatTheLinesGainedAndSmallTypeCountsAsDrawn() {
        assertEquals(20f * 1.3f * 0.5f, TextRoom.extra(listOf(20f), 1.5f), 0.01f)
        assertEquals(TextRoom.extra(listOf(16f), 1.5f), TextRoom.extra(listOf(12f), 1.5f), 0f)
    }

    @Test fun iconsFollowTheTypeWithinLimits() {
        assertEquals(1.4f, TextRoom.icon(1.4f), 0f)
        assertEquals(0.75f, TextRoom.icon(0.6f), 0f)
        assertEquals(2f, TextRoom.icon(3f), 0f)
    }
}
