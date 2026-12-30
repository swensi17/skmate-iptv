package tv.own.owntv.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.View
import android.widget.FrameLayout
import kotlin.math.roundToInt
import tv.own.owntv.player.CINEMA_SCOPE
import tv.own.owntv.player.ZOOM_135_FACTOR
import tv.own.owntv.player.ZOOM_CROP_FACTOR
import tv.own.owntv.player.ZoomMode

/** A site's picture in its window: [width] by [height] in the middle, then drawn [across] and [down] times that. */
internal data class SitePicture(val width: Float, val height: Float, val across: Float, val down: Float)

/** The sites show every film in a wide 16:9 box, so the aspects of the film player are made of that box. */
internal fun sitePicture(wide: Float, tall: Float, zoom: ZoomMode): SitePicture {
    val (w, h) = boxIn(wide, tall, WIDE)
    fun into(aspect: Float) = boxIn(wide, tall, aspect).let { (x, y) -> SitePicture(w, h, x / w, y / h) }
    return when (zoom) {
        ZoomMode.FILL -> SitePicture(w, h, ZOOM_CROP_FACTOR, ZOOM_CROP_FACTOR)
        ZoomMode.SCALE_135 -> SitePicture(w, h, ZOOM_135_FACTOR, ZOOM_135_FACTOR)
        ZoomMode.STRETCH -> SitePicture(w, h, wide / w, tall / h)
        ZoomMode.FORCE_4_3 -> into(OLD_TV)
        ZoomMode.FORCE_239 -> into(CINEMA_SCOPE)
        ZoomMode.FIT, ZoomMode.ORIGINAL, ZoomMode.FORCE_16_9 -> SitePicture(w, h, 1f, 1f)
    }
}

/** The largest box of [aspect] within [wide] by [tall]. */
private fun boxIn(wide: Float, tall: Float, aspect: Float): Pair<Float, Float> =
    if (aspect >= wide / tall) wide to wide / aspect else tall * aspect to tall

/**
 * Holds a site's [player]. YouTube writes the clip's name along the top edge of its player and links along the bottom
 * one: the player is laid out [spare] pixels taller than the picture on both sides, and only the picture is seen.
 */
@SuppressLint("ViewConstructor")
internal class SiteFrame(context: Context, val player: View, private val spare: Int) : FrameLayout(context) {
    var zoom = ZoomMode.FIT
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    init {
        addView(player)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wide = MeasureSpec.getSize(widthMeasureSpec)
        val tall = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(wide, tall)
        if (wide == 0 || tall == 0) return
        val picture = sitePicture(wide.toFloat(), tall.toFloat(), zoom)
        player.measure(exactly(picture.width.roundToInt()), exactly(picture.height.roundToInt() + 2 * spare))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val wide = right - left
        val tall = bottom - top
        if (wide == 0 || tall == 0) return
        val x = (wide - player.measuredWidth) / 2
        val y = (tall - player.measuredHeight) / 2
        player.layout(x, y, x + player.measuredWidth, y + player.measuredHeight)
        val picture = sitePicture(wide.toFloat(), tall.toFloat(), zoom)
        player.pivotX = player.measuredWidth / 2f
        player.pivotY = player.measuredHeight / 2f
        player.scaleX = picture.across
        player.scaleY = picture.down
        clipBounds = seen(picture, wide, tall)
    }

    /** What of the frame is the picture; null when it is all of it, and nothing has to be cut. */
    private fun seen(picture: SitePicture, wide: Int, tall: Int): Rect? {
        val w = (picture.width * picture.across).roundToInt()
        val h = (picture.height * picture.down).roundToInt()
        if (w >= wide && h >= tall) return null
        val x = maxOf(0, (wide - w) / 2)
        val y = maxOf(0, (tall - h) / 2)
        return Rect(x, y, wide - x, tall - y)
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
}

private const val WIDE = 16f / 9f
private const val OLD_TV = 4f / 3f
