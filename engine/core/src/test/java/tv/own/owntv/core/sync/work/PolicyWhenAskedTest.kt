package tv.own.owntv.core.sync.work

import androidx.work.ExistingWorkPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/** The playlist menu's refresh was dropped while the daily one waited for its turn, unseen. */
class PolicyWhenAskedTest {
    @Test
    fun `a press takes the place of a refresh that only waits`() {
        assertEquals(ExistingWorkPolicy.REPLACE, policyWhenAsked(listOf(setOf(TAG_AUTOMATIC) to true)))
        assertEquals("already writing", ExistingWorkPolicy.KEEP, policyWhenAsked(listOf(setOf(TAG_AUTOMATIC) to false)))
        assertEquals("asked for already", ExistingWorkPolicy.KEEP, policyWhenAsked(listOf(setOf("epg-sync") to true)))
        assertEquals(ExistingWorkPolicy.KEEP, policyWhenAsked(emptyList()))
    }
}
