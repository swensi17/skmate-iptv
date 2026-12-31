package tv.own.owntv.features.shell

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.settings.ClockColors
import tv.own.owntv.features.shell.components.StageClock
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette

/** The clock over a dark screen is light text and nothing else: a shadow or a glow would be darker than the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StageClockTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `no shadow behind the clock`() {
        screen.setContent {
            CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) {
                Box(Modifier.fillMaxSize().background(Page), contentAlignment = Alignment.Center) {
                    StageClock(weatherInfo = null, fahrenheit = false, colors = ClockColors())
                }
            }
        }
        screen.waitForIdle()
        val pixels = screen.runOnUiThread {
            val view = screen.activity.findViewById<View>(android.R.id.content)
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(picture))
            IntArray(view.width * view.height).also {
                picture.getPixels(it, 0, view.width, 0, 0, view.width, view.height)
            }
        }
        val page = Page.toArgb()
        assertTrue("the clock is there", pixels.any { it != page })
        assertEquals("darker than the screen", 0, pixels.count { red(it) < red(page) - ROUNDING })
    }

    private fun red(color: Int) = android.graphics.Color.red(color)

    private companion object {
        val Page = Color(0xFF404040)
        const val ROUNDING = 2
    }
}
