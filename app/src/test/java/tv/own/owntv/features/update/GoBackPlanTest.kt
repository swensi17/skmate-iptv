package tv.own.owntv.features.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.update.ReleaseArchive

class GoBackPlanTest {

    private val backup = SaveStep.Done("SkMate-IPTV-backup.own")
    private val apk = SaveStep.Done("SkMate-IPTV-v2.7.7.apk")

    @Test
    fun `the app may be removed only when both files are saved`() {
        assertFalse(GoBackPlan().mayRemove)
        assertFalse(GoBackPlan(backup = backup).mayRemove)
        assertFalse(GoBackPlan(apk = apk).mayRemove)
        assertFalse(GoBackPlan(backup, SaveStep.Working(99)).mayRemove)
        assertFalse(GoBackPlan(backup, SaveStep.Failed(ReleaseArchive.Problem.NETWORK)).mayRemove)
        assertTrue(GoBackPlan(backup, apk).mayRemove)
    }

    @Test
    fun `another version needs its own file and keeps the backup`() {
        val plan = GoBackPlan(backup, apk, version = "2.7.7")
        assertEquals(plan, plan.towards("2.7.7"))
        val other = plan.towards("2.8.0")
        assertEquals(backup, other.backup)
        assertEquals(SaveStep.Idle, other.apk)
        assertFalse(other.mayRemove)
    }

    @Test
    fun `a download of the version left behind changes nothing`() {
        val plan = GoBackPlan(backup, version = "2.8.0")
        assertEquals(plan, plan.withApk("2.7.7", apk))
        assertEquals(apk, plan.withApk("2.8.0", apk).apk)
    }

    @Test
    fun `profiles behind a PIN stay out unless in use`() {
        val all = listOf(profile(1, null), profile(2, "hash"), profile(3, "hash"))
        assertEquals(setOf(1L, 2L), openProfiles(all, activeId = 2))
        assertEquals(setOf(1L), openProfiles(all, activeId = 1))
    }

    private fun profile(id: Long, pin: String?) = ProfileEntity(id = id, name = "p$id", avatarColor = 0, pinHash = pin)
}
