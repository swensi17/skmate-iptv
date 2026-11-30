package tv.own.owntv.core.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.util.Pin

class AdultLockRulesTest {
    @Test
    fun ownPinWinsOverTheProfilesAndTheDefault() {
        val own = Pin.hash("4821")
        assertTrue(AdultLock.matches("4821", own, Pin.hash("1111")))
        assertFalse(AdultLock.matches("1111", own, Pin.hash("1111")))
        assertFalse(AdultLock.matches("0000", own, null))
        assertTrue(AdultLock.matches("0000", null, null))
        assertTrue(AdultLock.matches("1111", null, Pin.hash("1111")))
    }

    @Test
    fun theResetCountsNoMoreThanOneStepAtATime() {
        assertEquals(AdultLock.RESET_MS - AdultLock.RESET_TICK_MS, AdultLock.resetLeftAfter(AdultLock.RESET_MS, 8 * 3_600_000L))
        assertEquals(AdultLock.RESET_MS, AdultLock.resetLeftAfter(AdultLock.RESET_MS, -5L))
        assertEquals(0L, AdultLock.resetLeftAfter(1_000L, 60_000L))
    }

    @Test
    fun channelsAreAdultByTheirOwnName() {
        listOf("Playboy TV", "Brazzers TV Europe", "Русская ночь", "XXL 18+", "Эротика HD").forEach {
            assertTrue(it, AdultCategoryClassifier.isAdultChannel(it))
        }
        listOf("Sex and the City", "Первый канал", "Adult Swim", "Кино 24", "Discovery").forEach {
            assertFalse(it, AdultCategoryClassifier.isAdultChannel(it))
        }
    }
}
