package tv.own.owntv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * A long text in a place [lines] high (at least and at most) that is read to its end without a key: what does not
 * fit turns over by itself, a page at a time, slowly enough to be read, and starts again. Nothing moves between two
 * pages, so it costs a weak box no more than text standing still.
 */
@Composable
fun wholeText(text: String, style: TextStyle, color: Color, lines: IntRange, modifier: Modifier = Modifier) {
    val most = lines.last
    val tall = style.copy(lineHeight = style.fontSize * LINE_SHARE)
    val line = with(LocalDensity.current) { tall.lineHeight.toDp() }
    // Another text starts from its first line.
    key(text) {
        val scroll = rememberScrollState()
        LaunchedEffect(most) {
            // Its size is known after the first layout; a text that fits is left alone.
            snapshotFlow { scroll.viewportSize }.first { it > 0 }
            if (scroll.maxValue == 0 || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
            val linePx = (scroll.viewportSize / most).coerceAtLeast(1)
            val stay = PAGE_LEAST_MS + LINE_MS * most
            while (true) {
                delay(stay)
                // The last line seen stays on top of the next page, so the eye does not lose its place.
                val page = linePx * (most - 1).coerceAtLeast(1)
                val atEnd = scroll.value >= scroll.maxValue
                scroll.animateScrollTo(if (atEnd) 0 else (scroll.value + page).coerceAtMost(scroll.maxValue))
            }
        }
        Box(
            modifier.heightIn(min = line * lines.first, max = line * most + SLACK)
                .verticalScroll(scroll, enabled = false),
        ) { Text(text, style = tall, color = color) }
    }
}

private const val LINE_SHARE = 1.4f

/** Reading time of one line, and what every page gets on top. */
private const val LINE_MS = 2_500L
private const val PAGE_LEAST_MS = 2_000L

/** Rounding of the lines' heights must not cut the last one. */
private val SLACK = 1.dp
