@file:Suppress("MagicNumber", "MaxLineLength")

package tv.own.owntv.features.kino

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.ui.stage.PictureStrip

/** The dark grey the studios' marks and the posters of a genre stand on, in every theme: the marks are light. */
internal val KinoPlate = Color(0xFF30363B)

/** Under words over a picture: one even strip at its foot. */
internal val KinoShade = PictureStrip

/** A studio's mark whole on its plate; [name] stands there while there is no mark. */
@Composable
internal fun BoxScope.kinoStudioArt(tile: KinoTile, width: Dp, radius: Dp, name: @Composable () -> Unit) {
    var isBroken by remember(tile.pic) { mutableStateOf(false) }
    Box(Modifier.matchParentSize().background(KinoPlate, RoundedCornerShape(radius)), contentAlignment = Alignment.Center) {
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

/** The best film of a genre or a collection, its poster whole in the middle of the plate. The rest of [fan] is not asked for. */
@Composable
internal fun BoxScope.kinoFanArt(fan: List<String>, width: Dp, radius: Dp) {
    val unit = width / FAN_WIDTH
    Box(Modifier.matchParentSize().background(KinoPlate, RoundedCornerShape(radius)), contentAlignment = Alignment.Center) {
        fan.firstOrNull()?.let {
            AsyncImage(
                kinoPicture(it, unit * FRONT_WIDE), contentDescription = null,
                Modifier.size(unit * FRONT_WIDE, unit * FRONT_TALL).clip(RoundedCornerShape(unit * FRONT_ROUND)),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** A still or a poster [width] across, with a [KinoShade] and words at its foot. */
@Composable
internal fun BoxScope.kinoStillArt(url: String?, width: Dp, words: @Composable BoxScope.() -> Unit) {
    Box(Modifier.matchParentSize().background(KinoPlate)) {
        if (url != null) {
            AsyncImage(kinoPicture(url, width), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        words()
    }
}

private const val MARK_WIDE = 164f / 236
private const val MARK_TALL = 78f / 236
private const val FAN_WIDTH = 336
private const val FRONT_WIDE = 132
private const val FRONT_TALL = 198
private const val FRONT_ROUND = 4
