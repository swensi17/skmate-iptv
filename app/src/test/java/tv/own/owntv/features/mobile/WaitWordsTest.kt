package tv.own.owntv.features.mobile

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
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
    private var isWaited by mutableStateOf(true)
    private var comes = false

    private fun count(text: Int) =
        screen.onAllNodesWithText(screen.activity.getString(text)).fetchSemanticsNodes().size

    private fun show(isLive: Boolean) {
        screen.mainClock.autoAdvance = false
        screen.setContent { if (isWaited) WaitWords(isOffline, isLive, { comes }) }
        screen.mainClock.advanceTimeByFrame()
    }

    /** The clock of the test stands still: the change is told to the screen first, and then the frame is drawn. */
    private fun waits(isOn: Boolean) {
        screen.runOnIdle {
            isWaited = isOn
            Snapshot.sendApplyNotifications()
        }
        screen.mainClock.advanceTimeByFrame()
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
    fun `a stream read anew and opened again within its time is not called silent`() {
        comes = true
        show(isLive = true)
        // Three seconds it stands, eight it is read anew, and then it is opened again.
        screen.mainClock.advanceTimeBy(11_000)
        comes = false
        screen.mainClock.advanceTimeBy(5_000)
        comes = true
        screen.mainClock.advanceTimeBy(2_000)
        assertEquals(0, count(R.string.player_error_title_signal))
        screen.mainClock.advanceTimeBy(4_000)
        assertEquals(1, count(R.string.player_error_title_signal))
    }

    @Test
    fun `the words go with the first picture, and the next wait begins anew`() {
        show(isLive = true)
        screen.mainClock.advanceTimeBy(11_000)
        assertEquals(1, count(R.string.player_error_title_signal))
        waits(false)
        assertEquals(0, count(R.string.player_error_title_signal))
        waits(true)
        screen.mainClock.advanceTimeBy(5_000)
        assertEquals(0, count(R.string.player_error_title_signal))
        screen.mainClock.advanceTimeBy(6_000)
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
