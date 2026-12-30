package tv.own.owntv.features.shell.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.player.SeekSpan
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** What stands at the two ends of the player's line, as text. */
internal data class LineTimes(val passed: String, val left: String)

/** The two add up to the whole length to the second; null while the length is unknown: the line then stands alone. */
internal fun lineTimes(positionMs: Long, lengthMs: Long): LineTimes? {
    if (lengthMs <= 0) return null
    val at = positionMs.coerceIn(0, lengthMs) / SECOND_MS
    return LineTimes(clockOf(at * SECOND_MS), "\u2212" + clockOf((lengthMs / SECOND_MS - at) * SECOND_MS))
}

/**
 * Whether the programme's times belong at the ends of the line. Going through an archive the line shows a few hours
 * ([span]): the programme is a piece of it, and its times at the ends would argue with the dot.
 */
internal fun timesAtEnds(span: SeekSpan?, startMs: Long?, stopMs: Long?): Boolean =
    span == null || (span.from == startMs && span.to == stopMs)

/** The programme's two times side by side, under a line that is longer than the programme. */
@Composable
internal fun timesUnderLine(positionMs: Long, lengthMs: Long, runs: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(LINE_GAP.mpx), verticalAlignment = Alignment.CenterVertically) {
        lineEnd(positionMs, lengthMs, runs, atStart = true)
        lineEnd(positionMs, lengthMs, runs, atStart = false)
    }
}

/**
 * The player's line with the time gone by on its left and the time to go on its right, the same for a channel, its
 * archive, a film and a recording. Media time runs left to right in every language. A weak box redraws the channel's
 * card every few seconds only: with [runs] the seconds go on here by themselves until the next [positionMs].
 */
@Composable
internal fun timedLine(
    positionMs: Long,
    lengthMs: Long,
    runs: Boolean = false,
    line: @Composable RowScope.() -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LINE_GAP.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lengthMs > 0) lineEnd(positionMs, lengthMs, runs, atStart = true)
            line()
            if (lengthMs > 0) lineEnd(positionMs, lengthMs, runs, atStart = false)
        }
    }
}

/** One end of the line. */
@Composable
private fun lineEnd(positionMs: Long, lengthMs: Long, runs: Boolean, atStart: Boolean) {
    var since by remember(positionMs) { mutableLongStateOf(0L) }
    LaunchedEffect(positionMs, runs) {
        while (runs) {
            delay(SECOND_MS)
            since += SECOND_MS
        }
    }
    val times = lineTimes(positionMs + since, lengthMs) ?: return
    Box(
        Modifier.widthIn(min = END_W.mpx),
        contentAlignment = if (atStart) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Text(
            if (atStart) times.passed else times.left,
            style = clockStyle(END_TEXT, END_WEIGHT), color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Figures of one width: running, they do not shake what is beside them. */
@Composable
internal fun clockStyle(size: Int, weight: Int): TextStyle = stageText(size, weight).copy(fontFeatureSettings = "tnum")

/** "49:55" or "1:00:00". */
internal fun clockOf(ms: Long): String {
    val s = ms / SECOND_MS
    val h = s / HOUR_SEC
    val m = s % HOUR_SEC / MINUTE_SEC
    val sec = s % MINUTE_SEC
    return if (h > 0) {
        "%d:%02d:%02d".format(java.util.Locale.ROOT, h, m, sec)
    } else {
        "%d:%02d".format(java.util.Locale.ROOT, m, sec)
    }
}

private const val SECOND_MS = 1000L
private const val MINUTE_SEC = 60
private const val HOUR_SEC = 3600
private const val LINE_GAP = 18
private const val END_W = 76
private const val END_TEXT = 22
private const val END_WEIGHT = 600
