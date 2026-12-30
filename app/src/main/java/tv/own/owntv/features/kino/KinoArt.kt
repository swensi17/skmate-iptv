@file:Suppress("MagicNumber", "MaxLineLength")

package tv.own.owntv.features.kino

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import kotlin.math.tan
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.ui.stage.drawBoxShadow

/** The dark grey the studios' marks and the fans of posters stand on, in every theme: the marks are light. */
private val Plate = Brush.verticalGradient(listOf(Color(0xFF383F45), Color(0xFF2B3035)))
private val PlateMiddle = Color(0xFF30363B)

/** Under words over a picture: clear at the top, dark at the foot. */
internal val KinoShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f)))

/** The shadow a studio's card and the front poster of a fan throw; a weak TV goes without. */
private fun Modifier.throwsShadow(alpha: Float, blur: Dp, down: Dp, radius: Dp) = drawBehind {
    drawBoxShadow(Color.Black.copy(alpha = alpha), blur.toPx(), radius.toPx(), dy = down.toPx())
}

/** A studio's mark whole on its plate; [name] stands there while there is no mark. */
@Composable
internal fun BoxScope.kinoStudioArt(tile: KinoTile, width: Dp, radius: Dp, name: @Composable () -> Unit) {
    var isBroken by remember(tile.pic) { mutableStateOf(false) }
    Box(
        Modifier.matchParentSize().throwsShadow(alpha = 0.28f, width * 0.076f, width * 0.025f, radius)
            .background(Plate, RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center,
    ) {
        if (tile.pic != null && !isBroken) {
            AsyncImage(
                kinoPicture(tile.pic, width * MARK_WIDE), contentDescription = null, Modifier.size(width * MARK_WIDE, width * MARK_TALL),
                contentScale = ContentScale.Fit, onError = { isBroken = true },
            )
        } else {
            name()
        }
    }
}

/**
 * The three best films of a collection: the first in front and out over the top edge, two more look out from behind
 * it. The slant is drawn at once with the poster: no layers of their own, and nothing moves.
 */
@Composable
internal fun BoxScope.kinoFanArt(fan: List<String>, width: Dp, radius: Dp) {
    val unit = width / FAN_WIDTH
    Box(Modifier.matchParentSize().background(Plate, RoundedCornerShape(radius))) {
        fan.getOrNull(1)?.let { slanted(it, Modifier.align(Alignment.TopStart).offset(unit * SIDE_EDGE, unit * SIDE_TOP), unit, -1) }
        fan.getOrNull(2)?.let { slanted(it, Modifier.align(Alignment.TopEnd).offset(-unit * SIDE_EDGE, unit * SIDE_TOP), unit, 1) }
        fan.firstOrNull()?.let {
            AsyncImage(
                kinoPicture(it, unit * FRONT_WIDE), contentDescription = null,
                Modifier.align(Alignment.TopCenter).offset(y = unit * FRONT_TOP).size(unit * FRONT_WIDE, unit * FRONT_TALL)
                    .throwsShadow(alpha = 0.55f, unit * 22, unit * 10, unit * SIDE_ROUND)
                    .rounded(unit * SIDE_ROUND),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun slanted(url: String, modifier: Modifier, unit: Dp, way: Int) = AsyncImage(
    kinoPicture(url, unit * SIDE_WIDE), contentDescription = null,
    modifier.size(unit * SIDE_WIDE, unit * SIDE_TALL).rounded(unit * SIDE_ROUND, way * SLANT, PlateMiddle.copy(alpha = 0.2f)),
    contentScale = ContentScale.Crop,
)

/** Cut round and slanted about its middle, and dimmed by [veil]. */
private fun Modifier.rounded(radius: Dp, slant: Float = 0f, veil: Color = Color.Transparent) = drawWithCache {
    val shape = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(radius.toPx()))) }
    val lean = Matrix().apply {
        values[Matrix.SkewY] = slant
        values[Matrix.TranslateY] = -slant * size.width / 2
    }
    onDrawWithContent {
        withTransform({ transform(lean) }) {
            clipPath(shape) {
                this@onDrawWithContent.drawContent()
                if (veil.alpha > 0f) drawRect(veil)
            }
        }
    }
}

/** A still or a poster [width] across, with a [KinoShade] and words at its foot. */
@Composable
internal fun BoxScope.kinoStillArt(url: String?, width: Dp, words: @Composable BoxScope.() -> Unit) {
    Box(Modifier.matchParentSize().background(PlateMiddle)) {
        if (url != null) {
            AsyncImage(kinoPicture(url, width), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        words()
    }
}

private val SLANT = tan(Math.toRadians(6.0)).toFloat()
private const val MARK_WIDE = 164f / 236
private const val MARK_TALL = 78f / 236
private const val FAN_WIDTH = 336
private const val SIDE_EDGE = 10
private const val SIDE_TOP = 26
private const val SIDE_WIDE = 104
private const val SIDE_TALL = 172
private const val SIDE_ROUND = 4
private const val FRONT_TOP = -14
private const val FRONT_WIDE = 138
private const val FRONT_TALL = 207
