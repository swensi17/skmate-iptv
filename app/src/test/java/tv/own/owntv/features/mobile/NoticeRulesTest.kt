package tv.own.owntv.features.mobile

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.kit.sliderShare
import tv.own.owntv.ui.components.TvNotices

class NoticeRulesTest {
    @Test
    fun `the sheet goes with a push up and hardly gives down`() {
        assertEquals(-40f, NoticeRules.follow(-40f), 0f)
        assertTrue(NoticeRules.follow(40f) < 10f)
    }

    @Test
    fun `it leaves when pushed far or flicked up`() {
        assertTrue(NoticeRules.leaves(-50f, 0f, 100f))
        assertTrue(NoticeRules.leaves(-5f, -2_000f, 100f))
        assertFalse(NoticeRules.leaves(-10f, 0f, 100f))
        assertFalse("flicked back down", NoticeRules.leaves(-50f, 2_000f, 100f))
        assertFalse("pulled down", NoticeRules.leaves(20f, 0f, 100f))
    }

    @Test
    fun `an older message gives way unless it has a button`() {
        val new = notice(3)
        val plain = notice(2)
        val button = notice(1, TvNotices.Action("open") {})
        assertEquals(listOf(plain), NoticeRules.outdated(listOf(new, plain, button)))
    }

    private fun notice(id: Long, action: TvNotices.Action? = null) =
        TvNotices.Notice(id, "n$id", null, 1_000L, action = action)

    @Test
    fun `the drawing of the search page needs room`() {
        assertNull(artSize(150.dp))
        assertEquals(176.dp, artSize(700.dp))
        assertTrue(artSize(300.dp)!! < 176.dp)
    }

    @Test
    fun `a slider follows the reading direction`() {
        assertEquals(0.25f, sliderShare(25f, 100, rtl = false), 0f)
        assertEquals(0.75f, sliderShare(25f, 100, rtl = true), 0f)
        assertEquals(1f, sliderShare(500f, 100, rtl = false), 0f)
        assertEquals(0f, sliderShare(5f, 0, rtl = false), 0f)
    }

    @Test
    fun `a message is shown in the window on top`() {
        val page = Any()
        val over = Any()
        assertEquals(null, NoticeWindows.top)
        NoticeWindows.opened(page)
        NoticeWindows.opened(over)
        assertSame(over, NoticeWindows.top)
        // The lower one may be put away first.
        NoticeWindows.closed(page)
        assertSame(over, NoticeWindows.top)
        NoticeWindows.closed(over)
        assertEquals(null, NoticeWindows.top)
    }
}
