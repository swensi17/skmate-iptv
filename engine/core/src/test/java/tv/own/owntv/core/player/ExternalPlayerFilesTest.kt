package tv.own.owntv.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPlayerFilesTest {

    @Test
    fun downloadsAndRecordingsGoToAnotherPlayer() {
        assertTrue(isMediaFile("Фильм.MKV"))
        assertTrue(isMediaFile("rec-12.mp4"))
    }

    @Test
    fun theAppsOwnFilesDoNot() {
        assertFalse(isMediaFile("settings.preferences_pb"))
        assertFalse(isMediaFile("owntv.db"))
        assertFalse(isMediaFile("mp4"))
    }
}
