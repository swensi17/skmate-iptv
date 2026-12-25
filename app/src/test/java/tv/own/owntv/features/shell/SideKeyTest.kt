package tv.own.owntv.features.shell

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Test

class SideKeyTest {
    /** In Arabic the menu is on the right: the key that points at it opens it, as the left one does elsewhere. */
    @Test
    fun `the side keys follow the reading direction`() {
        assertEquals(Key.DirectionLeft, sideKey(Key.DirectionRight, fromRight = true))
        assertEquals(Key.DirectionRight, sideKey(Key.DirectionLeft, fromRight = true))
        assertEquals(Key.DirectionLeft, sideKey(Key.DirectionLeft, fromRight = false))
        assertEquals(Key.DirectionUp, sideKey(Key.DirectionUp, fromRight = true))
    }
}
