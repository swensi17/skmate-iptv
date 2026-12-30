@file:Suppress("FunctionNaming", "MagicNumber")

package tv.own.owntv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import tv.own.owntv.device.Device
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.ownTvTween
import tv.own.owntv.ui.theme.stageText

/**
 * The wait before a film: its own drawn name, pale, filling with light from the left as far as the opening has [come],
 * 0 to 1. A film without one, or one that is late, has its name in letters. Full, it leaves the picture.
 */
@Composable
internal fun FilmWait(face: FilmFace, come: Float, isOver: Boolean, modifier: Modifier = Modifier) {
    var isGone by remember { mutableStateOf(isOver) }
    LaunchedEffect(isOver) {
        if (isOver) delay(OUT_MS)
        isGone = isOver
    }
    if (isGone) return
    val share by animateFloatAsState(
        if (isOver) 1f else come,
        ownTvTween(if (isOver) FULL_MS else STEP_MS, LinearOutSlowInEasing), label = "filmCome",
    )
    val alpha by animateFloatAsState(
        if (isOver) 0f else 1f, ownTvTween(OUT_MS.toInt(), LinearEasing), label = "filmWait",
    )
    Box(
        modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(Color.Black)
            .semantics { contentDescription = face.name },
        Alignment.Center,
    ) {
        if (face.still != null) {
            AsyncImage(
                face.still, contentDescription = null, Modifier.fillMaxSize().graphicsLayer { this.alpha = STILL },
                contentScale = ContentScale.Crop,
            )
        }
        Column(Modifier.fillMaxWidth(WIDEST), horizontalAlignment = Alignment.CenterHorizontally) {
            FilmMark(face, Modifier.fills { share })
            face.line?.let {
                Text(
                    it, Modifier.padding(top = if (Device.mobile) 14.dp else 28.mpx), style = lineStyle, maxLines = 1,
                    color = Color.White.copy(alpha = 0.8f), overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The drawn name; till it is known whether there is one, nothing, and then the letters. */
@Composable
private fun FilmMark(face: FilmFace, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(face.logo) {
        ImageRequest.Builder(context).data(face.logo).size(coil3.size.Size.ORIGINAL).build()
    }
    val painter = key(face.logo) { rememberAsyncImagePainter(request) }
    var state by remember(face.logo) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    LaunchedEffect(painter) { painter.state.collect { state = it } }
    var isLate by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOGO_MS)
        isLate = true
    }
    // One of the two for the whole wait: a name in letters is not swapped for a drawn one.
    var isLetters by remember { mutableStateOf(false) }
    val hasLogo = state is AsyncImagePainter.State.Success
    val isNone = !face.isAsked && (face.logo == null || state is AsyncImagePainter.State.Error)
    LaunchedEffect(isLate, isNone, hasLogo) { if (!hasLogo && (isLate || isNone)) isLetters = true }
    when {
        isLetters -> Text(
            face.name, modifier, style = nameStyle, color = Color.White, textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        hasLogo -> DrawnName(painter, modifier)
    }
}

@Composable
private fun DrawnName(painter: Painter, modifier: Modifier) {
    val most: Pair<Dp, Dp> = if (Device.mobile) 260.dp to 130.dp else 640.mpx to 280.mpx
    val drawn = painter.intrinsicSize
    val (w, h) = markSize(drawn.width, drawn.height, most.first.value, most.second.value)
    Image(painter, contentDescription = null, modifier.size(w.dp, h.dp), contentScale = ContentScale.Fit)
}

/** A drawing [w] by [h] as large as fits into [mostW] by [mostH]; all of that for one that does not tell its size. */
internal fun markSize(w: Float, h: Float, mostW: Float, mostH: Float): Pair<Float, Float> {
    // NaN is no size either.
    val isSized = minOf(w, h) > 0f && maxOf(w, h) < Float.POSITIVE_INFINITY
    if (!isSized) return mostW to mostH
    val by = minOf(mostW / w, mostH / h)
    return w * by to h * by
}

/** Pale, and in full from the left as far as [share] says. */
private fun Modifier.fills(share: () -> Float): Modifier = drawWithContent {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, Size(size.width, size.height)), Paint().apply { alpha = PALE })
    drawContent()
    canvas.restore()
    clipRect(right = size.width * share().coerceIn(0f, 1f)) { this@drawWithContent.drawContent() }
}

private val nameStyle: TextStyle
    @Composable get() =
        if (Device.mobile) MobileType.Title.copy(fontSize = 34.sp, lineHeight = 39.sp) else stageText(76, 800)

private val lineStyle: TextStyle
    @Composable get() = if (Device.mobile) MobileType.Body else stageText(26, 500)

/** A logo that is not here by then: the name in letters. */
private const val LOGO_MS = 900L
private const val OUT_MS = 420L
private const val FULL_MS = 200
private const val STEP_MS = 500
private const val STILL = 0.3f
private const val PALE = 0.26f
private const val WIDEST = 0.8f
