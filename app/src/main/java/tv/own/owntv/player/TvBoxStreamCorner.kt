package tv.own.owntv.player

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import tv.own.owntv.R
import tv.own.owntv.core.settings.InfoClockPlace
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** What the stream is, for the TV-box info's line of what follows: set by the player around the info. */
val LocalTvBoxStreamFacts = androidx.compose.runtime.compositionLocalOf<StreamFacts?> { null }

/** Where the TV-box info shows its clock and date ([InfoClockPlace]), or null for none (Settings › Player). */
val LocalTvBoxCornerClock = androidx.compose.runtime.compositionLocalOf<Int?> { InfoClockPlace.TOP_RIGHT }

/**
 * Where the info's clock goes: nowhere while it is off ([on]), or while the clock over the picture ([overVideo], its
 * corner) already stands in the same top corner, where the two were drawn one on the other.
 */
fun infoClockPlace(on: Boolean, place: Int, overVideo: Int?): Int? =
    place.takeIf { on && !(it == overVideo && it != InfoClockPlace.BOTTOM_RIGHT) }

/**
 * The clock and the date in the corner chosen for them. Left and right are those of the screen in every language, as
 * the channel's own logo in the picture is. At the bottom right they stand above the info, whose height is
 * [infoHeight], and take no room from it.
 */
@Composable
internal fun BoxScope.tvBoxInfoClock(infoHeight: () -> Int) {
    val place = LocalTvBoxCornerClock.current ?: return
    val left = place == InfoClockPlace.TOP_LEFT
    val bottom = place == InfoClockPlace.BOTTOM_RIGHT
    val corner = when {
        bottom -> AbsoluteAlignment.BottomRight
        left -> AbsoluteAlignment.TopLeft
        else -> AbsoluteAlignment.TopRight
    }
    tvBoxStreamCorner(
        Modifier.align(corner)
            .then(if (bottom) Modifier.offset { IntOffset(0, -infoHeight() - ABOVE_INFO.dp.roundToPx()) } else Modifier)
            .padding(start = SIDE.dp, end = SIDE.dp, top = if (bottom) 0.dp else TOP.dp),
        if (left) AbsoluteAlignment.Left else AbsoluteAlignment.Right,
    )
}

/** Whether the TV-box info sits on a glass card: on in Settings › Player for those who like it, off by default. */
val LocalTvBoxGlass = androidx.compose.runtime.compositionLocalOf { false }

/** How large the programme's text is in the TV-box info, 1 = as drawn (Settings › Player › Programme text size). */
val LocalTvBoxInfoText = androidx.compose.runtime.compositionLocalOf { 1f }

/** The clock and the date of the TV-box info, set to the side they stand at. */
@Composable
internal fun tvBoxStreamCorner(modifier: Modifier, side: Alignment.Horizontal) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            // Waits for the next minute rather than ticking every second: the clock shows minutes only.
            kotlinx.coroutines.delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            now = System.currentTimeMillis()
        }
    }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val time = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val date = remember(locale) { DateTimeFormatter.ofPattern(DATE_PATTERN, locale) }
    val at = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val shade = Shadow(Color.Black.copy(alpha = SHADOW_ALPHA), blurRadius = SHADOW_BLUR)
    Column(modifier, horizontalAlignment = side, verticalArrangement = Arrangement.spacedBy(2.mpx)) {
        Text(
            at.format(time), style = stageText(CLOCK_TEXT, BOLD).copy(shadow = shade),
            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            at.format(date).replaceFirstChar { it.titlecase(locale) },
            style = stageText(DATE_TEXT, MEDIUM).copy(shadow = shade), color = Soft,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * "FHD 1080p", "50 fps", "H.264", "Stereo", "4.7 Mbps" on the right of the info's last line, each in the same white
 * outlined tag (as the preview's LIVE mark), refreshed every two seconds. Figures of even width, so the tags keep their
 * place as the bitrate moves. Those that do not fit are left out whole, the last first.
 */
@Composable
fun tvBoxStreamFacts(facts: StreamFacts) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    androidx.compose.ui.layout.Layout(content = { factParts(facts, locale).forEach { factTag(it) } }) { tags, limits ->
        val gap = 7.mpx.roundToPx()
        var end = 0
        val fitting = tags.map { it.measure(androidx.compose.ui.unit.Constraints()) }.takeWhile { tag ->
            val from = if (end == 0) 0 else end + gap
            (from + tag.width <= limits.maxWidth).also { if (it) end = from + tag.width }
        }
        val height = fitting.maxOfOrNull { it.height } ?: 0
        layout(end, height) {
            var x = 0
            fitting.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width + gap
            }
        }
    }
}

/** One figure of the stream: small soft text in a thin frame, quieter than the channel's name beside it. */
@Composable
private fun factTag(text: String) {
    Text(
        text, style = stageText(FACT_TEXT, SEMI_BOLD).copy(fontFeatureSettings = TABULAR), color = Soft,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .border(FACT_FRAME.mpx, Color.White.copy(alpha = FACT_FRAME_ALPHA), RoundedCornerShape(FACT_CORNER.mpx))
            .padding(horizontal = 7.mpx, vertical = 2.mpx),
    )
}

/** "5.1" for six channels: from there on one of them is the subwoofer. */
internal fun surroundLabel(channels: Int): String =
    if (channels >= SURROUND_CHANNELS) "${channels - 1}.1" else "$channels.0"

private const val SURROUND_CHANNELS = 6

/** The resolution, frames, codec, sound and speed, leaving out what is not known yet. */
@Composable
private fun factParts(facts: StreamFacts, locale: Locale): List<String> {
    val sound = when (val ch = facts.channels) {
        null -> null
        1 -> stringResource(R.string.player_audio_mono)
        2 -> stringResource(R.string.player_audio_stereo)
        else -> surroundLabel(ch)
    }?.replaceFirstChar { it.titlecase(locale) }
    return listOfNotNull(
        facts.height?.let(::resolutionLabel),
        facts.fps?.let(::standardFps)?.let { stringResource(R.string.player_stream_fps_whole, it) },
        facts.codec,
        sound,
        facts.kbps?.takeIf { it > 0 }?.let {
            stringResource(R.string.player_stream_mbps, String.format(locale, "%.1f", it / KBPS_PER_MBPS))
        },
    )
}

/**
 * A measured rate as TVs name it (49.6 is 50, 29.9 is 30), or null when it is near none of them: some decoders count
 * more pictures than are shown, and a wrong "113 fps" is worse than none.
 */
internal fun standardFps(fps: Float): Int? =
    STANDARD_FPS.firstOrNull { kotlin.math.abs(fps - it) / it < FPS_SNAP }

/**
 * "FHD 1080p", "UHD 2160p": the picture's height as TVs name it (1088 is 1080), with its class in front. A height
 * near no standard one is shown as it is.
 */
internal fun resolutionLabel(height: Int): String {
    val line = STANDARD_HEIGHTS.firstOrNull { kotlin.math.abs(height - it).toFloat() / it < HEIGHT_SNAP } ?: height
    val grade = when {
        line >= UHD_LINES -> "UHD"
        line >= QHD_LINES -> "2K"
        line >= FHD_LINES -> "FHD"
        line >= HD_LINES -> "HD"
        else -> "SD"
    }
    return "$grade ${line}p"
}

@Suppress("MagicNumber")
private val STANDARD_HEIGHTS = listOf(240, 288, 360, 480, 540, 576, 720, 1080, 1440, 2160, 4320)
private const val HEIGHT_SNAP = 0.03f
private const val UHD_LINES = 2160
private const val QHD_LINES = 1440
private const val FHD_LINES = 1080
private const val HD_LINES = 720

/** The frame rates television uses (film, PAL, NTSC and their doubles). */
@Suppress("MagicNumber")
private val STANDARD_FPS = listOf(24, 25, 30, 50, 60)
private const val FPS_SNAP = 0.06f
private const val FACT_FRAME = 1
private const val FACT_FRAME_ALPHA = 0.5f
private const val FACT_CORNER = 5
private const val TABULAR = "tnum"
private val Soft = Color.White.copy(alpha = 0.8f)
private const val MINUTE_MS = 60_000L
private const val SIDE = 44
private const val TOP = 32
private const val ABOVE_INFO = 12
private const val DATE_PATTERN = "EEE, d MMM"
private const val SHADOW_ALPHA = 0.6f
private const val SHADOW_BLUR = 8f
private const val CLOCK_TEXT = 44
private const val DATE_TEXT = 18
private const val FACT_TEXT = 15
private const val BOLD = 700
private const val SEMI_BOLD = 600
private const val MEDIUM = 500
private const val KBPS_PER_MBPS = 1000f
