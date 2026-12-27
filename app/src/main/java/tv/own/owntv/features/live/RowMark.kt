package tv.own.owntv.features.live

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.theme.ArchiveTagPrefs
import tv.own.owntv.ui.theme.fontGrowth
import tv.own.owntv.ui.theme.mpx

/**
 * Where a channel row's mark stands (on air, or watched before) so that it never lies over the archive tag in the
 * corner above it, in design pixels: under the tag, a little smaller when it must, and on a row too low for both
 * [beside] it, before the tag.
 */
internal data class RowMark(val top: Float, val size: Float, val beside: Boolean) {
    /** What a mark before the tag takes from the name. */
    val nameRoom: Int get() = if (beside) (size + 2 * GAP).toInt() else 0

    companion object {
        /** On air: a large mark in the row's middle. */
        const val PLAYING = 30f

        /** Watched before: a small one at its foot, this far from it. */
        const val WATCHED = 20f
        const val WATCHED_FOOT = 12f

        const val GAP = 3f
        private const val LEAST = 16f
        private const val TAG_PADDING = 6f
        private const val TAG_LINE = 23f

        fun tagHeight(font: Float): Float = TAG_PADDING + TAG_LINE * font

        /** The usual place of a mark: the one on air in the row's middle, a watched one at its foot. */
        fun of(height: Float, playing: Boolean, tag: Boolean, font: Float): RowMark =
            if (playing) {
                of(height, PLAYING, (height - PLAYING) / 2, tag, font)
            } else {
                of(height, WATCHED, height - WATCHED - WATCHED_FOOT, tag, font)
            }

        /**
         * [size] at [usualTop] in a row of this [height], moved when a [tag] is in the way or the row is too low for
         * the usual place: fifteen channels on a zoom of 135% put a watched mark over the row's top, and a padding less
         * than nothing closed the app at every start.
         */
        fun of(height: Float, size: Float, usualTop: Float, tag: Boolean, font: Float): RowMark {
            val under = tagHeight(font) + GAP
            val room = height - under - GAP
            return when {
                !tag || usualTop >= under -> minOf(size, height - 2 * GAP).coerceAtLeast(0f).let {
                    RowMark(maxOf(GAP, minOf(usualTop, height - it - GAP)), it, beside = false)
                }
                room >= LEAST -> minOf(size, room).let { RowMark(under + (room - it) / 2, it, beside = false) }
                else -> minOf(size, height - 2 * GAP).let { RowMark((height - it) / 2, it, beside = true) }
            }
        }
    }
}

/** The mark of a row [rowHeight] tall (null for the usual one) whose archive goes back [days], null for none. */
@Composable
internal fun rowMark(rowHeight: Dp?, playing: Boolean, days: Int?): RowMark {
    val height = (rowHeight ?: channelRowHeight()) / 1.mpx
    val tag = days != null && ArchiveTagPrefs.look != ArchiveTagPrefs.OFF
    return RowMark.of(height, playing, tag, fontGrowth())
}

/** Puts the mark in its place from the row's top end corner, [end] pixels from the edge when it is under the tag. */
@Composable
internal fun Modifier.rowMarkPlace(mark: RowMark, end: Int, days: Int?): Modifier {
    val before = if (mark.beside && days != null) archiveTagRoom(days, taken = 0) else end.mpx
    return padding(top = mark.top.mpx, end = before).size(mark.size.mpx)
}
