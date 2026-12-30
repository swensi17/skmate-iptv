package tv.own.owntv.features.settings

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Typing a guide's address while guides are being downloaded: nothing may take the field's focus. */
class GuideAddressTypingTest {
    @Test
    fun `the list read again under the open form moves nothing`() {
        assertFalse(rowIsGone(formOpen = true, contextId = -1L, listed = listOf(-2L)))
        assertFalse(rowIsGone(formOpen = true, contextId = null, listed = emptyList()))
    }

    @Test
    fun `without a form a deleted row gives way to its neighbour`() {
        assertTrue(rowIsGone(formOpen = false, contextId = -1L, listed = listOf(-2L)))
        assertFalse(rowIsGone(formOpen = false, contextId = -2L, listed = listOf(-2L)))
        assertFalse(rowIsGone(formOpen = false, contextId = null, listed = listOf(-2L)))
    }

    @Test
    fun `an arrow the keyboard passes on does not leave the field`() {
        assertTrue(listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown).all(::keepsTyping))
        assertFalse(keepsTyping(Key.Enter))
        assertFalse(keepsTyping(Key.Tab))
    }
}
