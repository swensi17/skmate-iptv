package tv.own.owntv.features.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.update.ReleaseAbi

class RestoreWayTest {

    @Test
    fun `each version is told the way it has`() {
        val ways = listOf("2.9.35", "2.9.34", "2.9.20", "2.9.19", "2.7.8", "2.7.7", "2.0.0").map(::restoreWay)
        val expected = listOf(
            RestoreWay.FIRST_SCREEN, RestoreWay.TV_LOOK, RestoreWay.TV_LOOK, RestoreWay.ADD_PLAYLIST,
            RestoreWay.ADD_PLAYLIST, RestoreWay.TV_STEPS, RestoreWay.TV_STEPS,
        )
        assertEquals(expected, ways)
    }

    @Test
    fun `phone screens came with 2_9_20`() {
        assertTrue(restoreWay("2.9.20").hasPhoneScreens)
        assertTrue(restoreWay("2.10.0").hasPhoneScreens)
        assertFalse(restoreWay("2.9.19").hasPhoneScreens)
    }

    @Test
    fun `the button that shows the backup is named as in that version`() {
        val buttons = listOf("2.9.35", "2.8.1", "2.7.8", "2.5.3", "2.5.2").map(::accessButton)
        val old = R.string.storage_allow_files
        assertEquals(listOf(R.string.files_grant, R.string.files_grant, old, old, null), buttons)
    }

    @Test
    fun `before 2_9_34 the channels are fetched by hand`() {
        val fetched = listOf("2.9.35", "2.9.34", "2.9.33", "2.9.20").map(::fetchesRestored)
        assertEquals(listOf(true, true, false, false), fetched)
    }

    @Test
    fun `a phone without 32-bit support is not led to an arm file`() {
        assertFalse(runsOnPhone("2.4.2", ReleaseAbi.ARM64, takes32Bit = false))
        assertTrue(runsOnPhone("2.4.3", ReleaseAbi.ARM64, takes32Bit = false))
        assertTrue(runsOnPhone("2.4.2", ReleaseAbi.ARM64, takes32Bit = true))
        assertTrue(runsOnPhone("2.0.0", ReleaseAbi.ARM, takes32Bit = true))
    }
}
