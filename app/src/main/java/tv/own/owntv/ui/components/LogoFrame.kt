package tv.own.owntv.ui.components

import androidx.compose.runtime.State
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter

/** The part of a logo without the empty white round it, as shares of its sides. */
internal data class LogoCrop(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Where the drawing stands inside an opaque logo's white field, or null when there is no such field. Providers draw
 * the same channels with a wide white frame, a narrow one or none, and in one list they came out in different sizes.
 * A picture that fills its frame from side to side loses the frame whole; letters keep a little white around them.
 * [pixels]: ARGB, row by row.
 */
internal fun whiteFrame(pixels: IntArray, width: Int, height: Int): LogoCrop? {
    if (minOf(width, height) < LEAST_SIDE) return null
    val field = WhiteField(pixels, width, height)
    // Only a frame on all four sides is a frame; most logos end at the first row.
    return field.takeIf { it.isFramed() }?.drawing()
}

private class WhiteField(private val pixels: IntArray, private val width: Int, private val height: Int) {
    private fun white(x: Int, y: Int) = isWhite(pixels[y * width + x])
    private fun rowWhite(y: Int) = (0 until width).all { white(it, y) }
    private fun columnWhite(x: Int) = (0 until height).all { white(x, it) }

    fun isFramed() = rowWhite(0) && rowWhite(height - 1) && columnWhite(0) && columnWhite(width - 1)

    /** Null for a blank picture and for a dot in the middle: blown up to the whole tile it would be no logo. */
    fun drawing(): LogoCrop? {
        val rows = (0 until height).filterNot(::rowWhite)
        val columns = (0 until width).filterNot(::columnWhite)
        val wide = columns.lastOrNull()?.minus(columns.first() - 1) ?: 0
        val high = rows.lastOrNull()?.minus(rows.first() - 1) ?: 0
        val dot = wide < width * LEAST_SHARE && high < height * LEAST_SHARE
        return if (dot) null else crop(columns.first()..columns.last(), rows.first()..rows.last(), maxOf(wide, high))
    }

    private fun crop(across: IntRange, down: IntRange, side: Int): LogoCrop {
        val air = if (isSolid(across, down)) 0f else side * AIR
        return LogoCrop(
            ((across.first - air) / width).coerceAtLeast(0f), ((down.first - air) / height).coerceAtLeast(0f),
            ((across.last + 1 + air) / width).coerceAtMost(1f), ((down.last + 1 + air) / height).coerceAtMost(1f),
        )
    }

    /** All four edges of the drawing are drawn nearly whole: a picture, not letters. */
    private fun isSolid(across: IntRange, down: IntRange): Boolean {
        val lines = listOf(down.first, down.last).map { y -> across.count { !white(it, y) } to across.count() } +
            listOf(across.first, across.last).map { x -> down.count { !white(x, it) } to down.count() }
        return lines.all { (drawn, all) -> drawn >= all * SOLID_EDGE }
    }
}

/** Opaque and as good as white: a JPEG's white is not even. */
private fun isWhite(argb: Int): Boolean =
    (argb ushr ALPHA_AT) >= NEAR_WHITE && ((argb shr RED_AT) and BYTE) >= NEAR_WHITE &&
        ((argb shr GREEN_AT) and BYTE) >= NEAR_WHITE && (argb and BYTE) >= NEAR_WHITE

/** [whole] drawn as if it were only its [crop], which may come after the first frame. */
internal class CroppedLogo(private val whole: Painter, private val crop: State<LogoCrop?>) : Painter() {
    private var plate = Path()
    private var plateFor = Size.Unspecified

    override val intrinsicSize: Size
        get() {
            val full = whole.intrinsicSize
            val c = crop.value
            if (c == null || !full.isSpecified) return full
            return Size(full.width * (c.right - c.left), full.height * (c.bottom - c.top))
        }

    override fun DrawScope.onDraw() {
        val c = crop.value
        if (c == null) {
            with(whole) { draw(size) }
            return
        }
        val full = Size(size.width / (c.right - c.left), size.height / (c.bottom - c.top))
        clipPath(plateOf(size)) {
            translate(-full.width * c.left, -full.height * c.top) { with(whole) { draw(full) } }
        }
    }

    /** The corners of the white left around the drawing, softened as the plates of the other logos are. */
    private fun plateOf(size: Size): Path {
        if (plateFor == size) return plate
        plateFor = size
        val round = CornerRadius(minOf(size.width, size.height) * CORNER)
        plate = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, round)) }
        return plate
    }
}

private const val LEAST_SIDE = 16
private const val LEAST_SHARE = 0.2f
private const val SOLID_EDGE = 0.7f
private const val AIR = 0.06f
private const val CORNER = 0.08f
private const val NEAR_WHITE = 236
private const val ALPHA_AT = 24
private const val RED_AT = 16
private const val GREEN_AT = 8
private const val BYTE = 0xFF
