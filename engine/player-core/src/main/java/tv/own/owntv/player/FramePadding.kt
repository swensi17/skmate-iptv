package tv.own.owntv.player

import kotlin.math.roundToInt

/**
 * How much larger the buffer libVLC draws is than the picture in it, 1 for no difference. A software decoder adds rows
 * under the picture (720 lines come in a buffer of 738), and the surface shows the whole buffer: a black strip at the
 * bottom and the picture squeezed above it. So the view is made larger by the same share, and what is past the
 * picture's place is cut off, as VLC for Android does.
 */
data class FramePadding(val width: Float, val height: Float) {
    fun widthOf(picture: Int): Int = (picture * width).roundToInt()

    fun heightOf(picture: Int): Int = (picture * height).roundToInt()

    companion object {
        val NONE = FramePadding(1f, 1f)

        fun of(width: Int, height: Int, visibleWidth: Int, visibleHeight: Int): FramePadding {
            if (visibleWidth <= 0 || visibleHeight <= 0) return NONE
            return FramePadding(share(width, visibleWidth), share(height, visibleHeight))
        }

        /** More than a decoder ever adds is a wrong answer, not a padding. */
        private fun share(buffer: Int, visible: Int): Float =
            (buffer.toFloat() / visible).takeIf { it in 1f..MOST } ?: 1f

        private const val MOST = 1.5f
    }
}
