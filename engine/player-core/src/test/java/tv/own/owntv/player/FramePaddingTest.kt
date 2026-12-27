package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class FramePaddingTest {
    /** The view's height for a picture 1080 px high on the screen: the rows added below stay outside its place. */
    @Test
    fun rowsUnderThePictureAreLeftOutside() {
        val padding = FramePadding.of(1280, 738, 1280, 720)
        assertEquals(1107, padding.heightOf(1080))
        assertEquals(1920, padding.widthOf(1920))
    }

    @Test
    fun exactBufferChangesNothing() = assertEquals(FramePadding.NONE, FramePadding.of(1920, 1080, 1920, 1080))

    @Test
    fun wrongNumbersChangeNothing() {
        assertEquals(FramePadding.NONE, FramePadding.of(1920, 1088, 0, 0))
        assertEquals(FramePadding.NONE, FramePadding.of(1280, 720, 1920, 1080))
        assertEquals(FramePadding.NONE, FramePadding.of(4000, 4000, 640, 480))
    }
}
