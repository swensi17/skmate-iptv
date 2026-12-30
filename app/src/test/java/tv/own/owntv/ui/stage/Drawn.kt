package tv.own.owntv.ui.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import org.junit.Assert.assertTrue

/** What the screen of a test looks like, pixel by pixel. For tests with the native graphics alone. */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.drawn(): Bitmap {
    waitForIdle()
    return runOnIdle {
        val content = activity.findViewById<View>(android.R.id.content)
        Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888).also { content.draw(Canvas(it)) }
    }
}

/** One pixel of the design is one of the screen. */
@Composable
internal fun Stage(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalDensity provides Density(DENSITY), content = content)

internal fun Bitmap.isAt(x: Int, y: Int, colour: Color, what: String = "") {
    val seen = getPixel(x, y)
    val asked = colour.toArgb()
    val apart = listOf(0, 8, 16).maxOf { abs((seen shr it and 0xFF) - (asked shr it and 0xFF)) }
    assertTrue("$what at $x,$y: ${Integer.toHexString(seen)}, not ${Integer.toHexString(asked)}", apart <= NEAR)
}

private const val DENSITY = 1.8f
private const val NEAR = 2
