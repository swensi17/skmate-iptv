package tv.own.owntv.features.mobile

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.rememberTouch

/** The rows of a list do not look for the motor of the phone: the first touch does, once for all of them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OneMotorTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var asked = 0

    private inner class Counting(base: Context) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSystemService(name: String): Any? {
            if (name == VIBRATOR_SERVICE || name == VIBRATOR_MANAGER_SERVICE) asked++
            return super.getSystemService(name)
        }
    }

    @Test
    fun `it is asked for once, at the first touch`() {
        val touches = mutableListOf<(MobileHaptics) -> Unit>()
        val counting = Counting(screen.activity)
        screen.setContent {
            CompositionLocalProvider(LocalContext provides counting) {
                repeat(ROWS) { touches += rememberTouch() }
            }
        }
        screen.waitForIdle()
        assertEquals("as the rows come", 0, asked)
        screen.runOnIdle { touches.forEach { it(MobileHaptics.TICK) } }
        assertTrue("$asked times", asked <= 1)
    }

    private companion object {
        const val ROWS = 30
    }
}
