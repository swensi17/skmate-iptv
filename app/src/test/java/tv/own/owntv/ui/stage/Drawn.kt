package tv.own.owntv.ui.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.unit.Density
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.size.Size
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertTrue

/** What the screen of a test looks like, pixel by pixel. For tests with the native graphics alone. */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.drawn(): Bitmap {
    waitForIdle()
    return runOnIdle {
        val content = activity.findViewById<View>(android.R.id.content)
        Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888).also { content.draw(Canvas(it)) }
    }
}

/** As after the first press of a key: the parts of the screen take the cursor, which under a finger they do not. */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.leaveTouch() {
    runOnIdle { activity.findViewById<View>(android.R.id.content).requestFocusFromTouch() }
    waitForIdle()
}

internal fun AndroidComposeTestRule<*, out ComponentActivity>.byTouch(): Boolean =
    activity.findViewById<View>(android.R.id.content).isInTouchMode

/** The pictures the screen is drawn with: one more than was asked for is one worked out by the page itself. */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.picturesDrawn(): Set<Bitmap> {
    waitForIdle()
    val seen = mutableSetOf<Bitmap>()
    return runOnIdle {
        val content = activity.findViewById<View>(android.R.id.content)
        val paper = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
        content.draw(
            object : Canvas(paper) {
                override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) {
                    seen += bitmap
                    super.drawBitmap(bitmap, src, dst, paint)
                }
            },
        )
        seen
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

/** Every picture is of one [colour] and is there at once; [onAsk] is told what was asked for. */
@OptIn(DelicateCoilApi::class)
internal fun AndroidComposeTestRule<*, out ComponentActivity>.plainPictures(colour: Color, onAsk: (Any) -> Unit = {}) {
    val plain = Bitmap.createBitmap(PLAIN, PLAIN, Bitmap.Config.ARGB_8888)
    val picture = plain.apply { eraseColor(colour.toArgb()) }.asImage()
    val answer = Interceptor { chain ->
        onAsk(chain.request.data)
        val changed = chain.request.transformations.fold(null as Bitmap?) { made, next ->
            next.transform(made ?: Bitmap.createScaledBitmap(plain, STILL_W, STILL_H, false), Size.ORIGINAL)
        }
        SuccessResult(changed?.asImage() ?: picture, chain.request, DataSource.MEMORY)
    }
    SingletonImageLoader.setUnsafe(
        ImageLoader.Builder(activity).coroutineContext(Dispatchers.Main.immediate).components { add(answer) }.build(),
    )
}

private const val PLAIN = 4
private const val STILL_W = 640
private const val STILL_H = 360
private const val DENSITY = 1.8f
private const val NEAR = 2
