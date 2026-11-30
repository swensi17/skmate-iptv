package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPatienceTest {

    private fun spent(played: Boolean, tries: Int, fatalAfter: Int = 6, droppedForMs: Long = 0L) =
        LivePreviewEngine.reconnectSpent(played, tries, fatalAfter, droppedForMs)

    @Test
    fun aChannelThatPlayedIsWaitedForThroughAMinuteOfNothing() =
        assertFalse(spent(played = true, tries = 12, droppedForMs = 65_000L))

    @Test
    fun butNotForEver() = assertTrue(spent(played = true, tries = 28, droppedForMs = LivePreviewEngine.DROP_PATIENCE_MS))

    @Test
    fun aChannelThatNeverPlayedStillGivesUpAfterItsTries() = assertTrue(spent(played = false, tries = 6))

    @Test
    fun aSilentServerIsStillOneTry() = assertTrue(spent(played = true, tries = 1, fatalAfter = 1))
}
