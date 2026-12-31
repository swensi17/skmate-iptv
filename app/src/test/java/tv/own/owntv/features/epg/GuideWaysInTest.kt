package tv.own.owntv.features.epg

import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.stage.drawn

/** The whole grid has one focus: what each row used to do of itself for a screen reader, a mouse and a finger. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuideWaysInTest : GuideGridScreen() {
    private val spoken = SemanticsMatcher("a live region") { SemanticsProperties.LiveRegion in it.config }

    private fun said(): String {
        screen.mainClock.advanceTimeBy(500)
        screen.waitForIdle()
        val node = screen.onNode(spoken).fetchSemanticsNode()
        return node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
    }

    @Test
    fun `a screen reader says the channel and the programme under the cursor`() {
        assertEquals("Канал 0, 0", said())
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        letGo(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Канал 0, 60", said())
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        letGo(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Канал 1, 60", said())
        screen.onNode(spoken).performSemanticsAction(SemanticsActions.OnClick)
        screen.onNode(spoken).performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(listOf(1L to "60"), watched.map { (ch, p) -> ch to p?.title })
        assertEquals(listOf(1L to "60"), menus.map { (ch, p) -> ch to p?.title })
    }

    @Test
    fun `a press and a hold fall on the programme under them in both directions`() {
        for (way in LayoutDirection.entries) {
            screen.runOnIdle { direction.value = way }
            screen.waitForIdle()
            watched.clear()
            menus.clear()
            // 6 px of the screen to a minute: 500 px along the hours is in the second hour.
            val hours = if (way == LayoutDirection.Ltr) 400f else 0f
            val at = Offset(hours + 500f, grid.stride * 1.5f)
            screen.onRoot().performTouchInput { click(at) }
            screen.waitForIdle()
            assertEquals("$way", listOf(1L to "60"), watched.map { (ch, p) -> ch to p?.title })
            screen.onRoot().performTouchInput { longClick(at.copy(y = grid.stride * 4.5f)) }
            screen.waitForIdle()
            assertEquals("$way", listOf(4L to "60"), menus.map { (ch, p) -> ch to p?.title })
            assertEquals(1, watched.size)
            assertEquals(4, grid.focused)
            assertTrue(grid.hasFocus)
        }
    }

    @Test
    fun `a channel with no programme still opens and is gone through by half an hour`() {
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(60 * MINUTE, grid.cursor)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        letGo(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(EMPTY, watched.single().first)
        assertNull(watched.single().second)
    }

    @Test
    fun `the rows are drawn in both directions and with large letters`() {
        repeat(LONG.toInt()) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        for (way in LayoutDirection.entries) {
            isDrawn(way, 1f)
            isDrawn(way, 1.3f)
        }
    }

    private fun isDrawn(way: LayoutDirection, size: Float) {
        screen.runOnIdle {
            direction.value = way
            font.floatValue = size
        }
        screen.waitForIdle()
        assertTrue("$way $size", grid.hasFocus)
        assertEquals("whole rows", 0f, grid.top % grid.stride)
        val picture = screen.drawn()
        // The lit tile is the one with the cursor, and it is on the hours' side, to their end.
        val row = grid.stride * grid.focused - grid.top.toInt()
        for (x in listOf(20, 1100)) {
            val at = x + if (way == LayoutDirection.Ltr) 400 else 0
            val lit = picture.getPixel(at, row + 12)
            val other = picture.getPixel(at, row - grid.stride + 12)
            assertTrue("$way $size at $at: ${Integer.toHexString(lit)}", lit != other)
        }
    }
}
