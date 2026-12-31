package tv.own.owntv.core.sync.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideTriedAtTest {
    @Test
    fun `a guide that failed waits for its turn and a new one does not`() {
        assertEquals(5L, EpgSyncWorker.triedAt(5L, null))
        assertEquals(0L, EpgSyncWorker.triedAt(null, "no channel"))
        assertNull(EpgSyncWorker.triedAt(null, null))
    }
}
