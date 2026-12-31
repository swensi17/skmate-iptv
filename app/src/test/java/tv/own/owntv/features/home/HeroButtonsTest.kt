package tv.own.owntv.features.home

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.stage.LocalInkFocus

/** On a light Home the button under the cursor was of the same grey as those beside it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class HeroButtonsTest {
    @get:Rule
    val screen = createComposeRule()

    @Test
    fun `the button under the cursor is dark on a light page`() {
        val seen = mutableListOf<Boolean>()
        screen.setContent { HeroButtons { seen += LocalInkFocus.current } }
        screen.waitForIdle()
        assertEquals(true, seen.last())
    }
}
