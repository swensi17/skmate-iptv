package tv.own.owntv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as ImageCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.LocalContext
import java.util.Calendar
import kotlinx.coroutines.delay
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.ui.theme.MotionPrefs

/**
 * A light snowfall behind the channels screen from 25 November to 14 January. Each flake is one ready picture
 * moved a few times a second: nothing is recomposed, and it is off on a slow box or with animations off.
 */
@Suppress("FunctionNaming")
@Composable
fun FestiveSnow(enabled: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val weak = remember { PlayerBudget.of(context).weakCpu }
    val season = remember {
        val today = Calendar.getInstance()
        inFestiveSeason(today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH))
    }
    val calm = weak || !MotionPrefs.active
    if (!enabled || !season || calm) return
    val flake = remember { flakePicture() }
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(FRAME_MS)
            seconds.floatValue += FRAME_MS / MS_IN_SECOND
        }
    }
    // The time is read while drawing only, so a step repaints this layer and composes nothing.
    Canvas(modifier.fillMaxSize()) {
        val t = seconds.floatValue
        for (i in 0 until FLAKES) {
            val speed = SLOWEST + (i % SPEEDS) * SPEED_STEP
            val x = (i * GOLDEN % 1f) * size.width
            val y = ((i * i * SPREAD % 1f) + t * speed) % 1f * (size.height + flake.height) - flake.height
            drawImage(flake, Offset(x, y), alpha = FAINTEST + (i % SPEEDS) * FAINT_STEP)
        }
    }
}

/** [month] is zero-based, as [Calendar] counts it. */
internal fun inFestiveSeason(month: Int, day: Int): Boolean = when (month) {
    Calendar.NOVEMBER -> day >= FIRST_DAY
    Calendar.DECEMBER -> true
    Calendar.JANUARY -> day <= LAST_DAY
    else -> false
}

private fun flakePicture(): ImageBitmap {
    val image = ImageBitmap(FLAKE_PX, FLAKE_PX)
    val half = FLAKE_PX / 2f
    ImageCanvas(image).drawCircle(Offset(half, half), half, Paint().apply { color = Color.White })
    return image
}

private const val FLAKES = 28
private const val FLAKE_PX = 7
private const val FRAME_MS = 50L
private const val MS_IN_SECOND = 1000f
private const val GOLDEN = 0.618f
private const val SPREAD = 0.371f
private const val SPEEDS = 4
private const val SLOWEST = 0.035f
private const val SPEED_STEP = 0.012f
private const val FAINTEST = 0.25f
private const val FAINT_STEP = 0.1f
private const val FIRST_DAY = 25
private const val LAST_DAY = 14
