package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.features.mobile.vod.around

class EpisodesAroundTest {
    @Test
    fun `a long season shows eight from the one before the next to watch`() {
        val all = (1..40).toList()
        assertEquals((1..8).toList(), around(all, -1))
        assertEquals((1..8).toList(), around(all, 0))
        assertEquals((14..21).toList(), around(all, 14))
        assertEquals((33..40).toList(), around(all, 39))
    }

    @Test
    fun `a season not much longer stays whole`() {
        assertEquals((1..10).toList(), around((1..10).toList(), 5))
    }
}
