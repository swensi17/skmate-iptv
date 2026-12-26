package tv.own.owntv.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureLookTest {
    private val full = PictureLook(LivePreviewEngine.State.PLAYING, shown = true, size = 960.dp to 540.dp, key = false)

    @Test fun theSamePictureGrowingOutOfThePreviewIsNotCovered() {
        val growing = full.copy(size = null)
        assertTrue(growing.goesOnAs(full))
        assertTrue(full.goesOnAs(growing))
    }

    @Test fun anotherChannelAndAnotherPlaceAre() {
        assertFalse(full.goesOnAs(full.copy(state = LivePreviewEngine.State.LOADING, shown = false)))
        assertFalse(full.goesOnAs(full.copy(size = 400.dp to 225.dp)))
        assertFalse(full.goesOnAs(full.copy(size = null, key = true)))
    }
}
