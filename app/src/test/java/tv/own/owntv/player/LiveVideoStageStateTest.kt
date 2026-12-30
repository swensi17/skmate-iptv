package tv.own.owntv.player

import android.graphics.Rect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LiveVideoStageStateTest {
    private val stage = LiveVideoStageState()
    private val preview = LiveVideoWindowState()
    private val full = LiveVideoWindowState()

    /** Preview and full screen at once: one window has the picture, so the other is not cut through to it. */
    @Test fun theWindowOpenedLastHasThePictureAlone() {
        stage.windows += preview
        stage.windows += full
        assertSame(full, stage.top)
        stage.windows -= full
        assertSame(preview, stage.top)
        stage.windows -= preview
        assertNull(stage.top)
    }

    /** Not laid out yet: the picture keeps its place instead of taking an empty one. */
    @Test fun aWindowWithNoPlaceYetDoesNotMoveThePicture() {
        stage.windows += preview
        assertFalse(stage.placeOfTop(Rect()))
    }
}
