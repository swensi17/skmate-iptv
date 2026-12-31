package tv.own.owntv.features.mobile

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.features.mobile.player.WaitWords

/** What is said while a channel is waited for. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h800dp")
class WaitWordsTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var isOffline by mutableStateOf(false)

    private fun count(text: Int) =
        screen.onAllNodesWithText(screen.activity.getString(text)).fetchSemanticsNodes().size

    private fun show(isLive: Boolean) {
        screen.mainClock.autoAdvance = false
        screen.setContent { WaitWords(isOffline, isLive) }
        screen.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `a silent channel is named after ten seconds, not at once`() {
        show(isLive = true)
        screen.mainClock.advanceTimeBy(9_000)
        assertEquals(0, count(R.string.player_error_title_signal))
        screen.mainClock.advanceTimeBy(2_000)
        assertEquals(1, count(R.string.player_error_title_signal))
    }

    @Test
    fun `no network is told at once and comes first`() {
        isOffline = true
        show(isLive = true)
        assertEquals(1, count(R.string.player_error_title_internet))
        screen.mainClock.advanceTimeBy(11_000)
        assertEquals(1, count(R.string.player_error_title_internet))
        assertEquals(0, count(R.string.player_error_title_signal))
    }

    @Test
    fun `a film is not called a channel`() {
        show(isLive = false)
        screen.mainClock.advanceTimeBy(11_000)
        assertEquals(0, count(R.string.player_error_title_signal))
    }
}
