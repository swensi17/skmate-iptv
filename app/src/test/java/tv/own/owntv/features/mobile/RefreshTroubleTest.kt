package tv.own.owntv.features.mobile

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.R
import tv.own.owntv.core.sync.SyncResult
import tv.own.owntv.core.sync.SyncWarning
import tv.own.owntv.core.sync.SyncWarningKind
import tv.own.owntv.core.sync.notLoadedText
import tv.own.owntv.features.mobile.playlist.trouble

/** A refresh that failed left the playlist's row on a phone as if nothing had happened. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RefreshTroubleTest {
    private val res = InstrumentationRegistry.getInstrumentation().targetContext.resources

    @Test
    fun `an empty playlist is named as one`() {
        val failed = SyncResult.Failed("Empty playlist: EXTM3U and no entries")
        assertEquals(res.getString(R.string.sync_error_playlist_empty), failed.trouble(res, online = true))
    }

    @Test
    fun `a section that did not come is named`() {
        val lost = listOf(SyncWarning(phase = "LIVE", kind = SyncWarningKind.NOT_LOADED))
        val line = SyncResult.Success(warnings = lost).trouble(res, online = true)
        assertEquals(lost.notLoadedText(res), line)
        assertEquals(true, line != null)
    }

    @Test
    fun `a good refresh and a stopped one say nothing`() {
        assertNull(SyncResult.Success().trouble(res, online = true))
        assertNull(SyncResult.Cancelled.trouble(res, online = true))
    }
}
