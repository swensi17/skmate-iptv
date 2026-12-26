@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** What a part of a drawing is painted with: the drawings follow the theme and the accent. */
internal enum class ArtPaint { SOFT, ACCENT, LINE, CARD, PAGE, MUTED, WARM, ON }

/** One shape of a drawing, on a field of 160 by 120. Filled, or a line [stroke] wide. */
internal class ArtLayer(val paint: ArtPaint, val stroke: Float, val path: String)

/** The drawings over an empty page or a failure. A few shapes each: nothing moves and nothing comes from the network. */
internal enum class MobileArt { SIGNAL, CHANNELS, FILMS, SHOWS, SEARCH, RECORDINGS, GUIDE, PLAYLIST, LINK, UPDATE, ARCHIVE }

/** What lies behind every drawing in the file. */
private const val GROUND = "GROUND"

/** The drawings of the file, by name; a line without spaces begins the next one. */
internal fun readArt(lines: List<String>): Map<String, List<ArtLayer>> {
    val drawings = LinkedHashMap<String, MutableList<ArtLayer>>()
    lines.filter { it.isNotBlank() && !it.startsWith('#') }.forEach { line ->
        val parts = line.split(' ', limit = LAYER_PARTS)
        if (parts.size < LAYER_PARTS) {
            drawings[line] = mutableListOf()
        } else {
            drawings.values.last() += ArtLayer(ArtPaint.valueOf(parts[0]), parts[1].toFloat(), parts[2])
        }
    }
    return drawings
}

private const val LAYER_PARTS = 3

/** Read once, at the first drawing shown. */
private object ArtFile {
    private var drawings: Map<String, List<ArtLayer>>? = null

    fun layers(context: Context, art: MobileArt): List<ArtLayer> {
        val all = drawings ?: context.resources.openRawResource(R.raw.mobile_art).bufferedReader().use { readArt(it.readLines()) }.also { drawings = it }
        return all.getValue(GROUND) + all.getValue(art.name)
    }
}

private const val FIELD_WIDTH = 160f
private const val FIELD_HEIGHT = 120f
private const val SOFT_ALPHA = 0.16f
private const val MUTED_ALPHA = 0.2f
private const val NEUTRAL_ALPHA = 0.45f
private const val LIGHT_PAGE = 0.5f
private const val CARD_ALPHA = 0.08f
private val Warm = Color(red = 1f, green = 0.42f, blue = 0.34f)
private val OverPicture = Color(red = 0.13f, green = 0.14f, blue = 0.16f)

/** White on white would leave nothing of a drawing: without a colour its body is a grey between the lines and the page. */
@Composable
private fun artAccent(ink: Color, page: Color): Color = if (neutralAccent) ink.copy(alpha = NEUTRAL_ALPHA).compositeOver(page) else mobileAccent

/** [overPicture]: drawn on the darkened video, where the theme's own colours would be lost. */
@Composable
internal fun MobileArtwork(art: MobileArt, width: Dp = 168.dp, overPicture: Boolean = false) {
    val ink = if (overPicture) Color.White else StageColors.Text
    val page = if (overPicture) OverPicture else LocalStagePalette.current.page
    val card = if (page.red > LIGHT_PAGE) Color.White else Color.White.copy(alpha = CARD_ALPHA).compositeOver(page)
    val accent = artAccent(ink, page)
    val context = LocalContext.current
    val shapes = remember(art) {
        ArtFile.layers(context, art).map { layer ->
            val style = if (layer.stroke > 0f) Stroke(layer.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round) else Fill
            Triple(PathParser().parsePathString(layer.path).toPath(), layer.paint, style)
        }
    }
    Canvas(Modifier.width(width).aspectRatio(FIELD_WIDTH / FIELD_HEIGHT)) {
        scale(size.width / FIELD_WIDTH, Offset.Zero) {
            shapes.forEach { (path, paint, style) ->
                val color = when (paint) {
                    ArtPaint.SOFT -> accent.copy(alpha = SOFT_ALPHA)
                    ArtPaint.ACCENT -> accent
                    ArtPaint.LINE -> ink
                    ArtPaint.CARD -> card
                    ArtPaint.PAGE -> page
                    ArtPaint.MUTED -> ink.copy(alpha = MUTED_ALPHA)
                    ArtPaint.WARM -> Warm
                    ArtPaint.ON -> Color.White
                }
                drawPath(path, color, style = style)
            }
        }
    }
}
