package tv.own.owntv.features.epg

import android.util.LruCache
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints

/**
 * Lines of one style, measured once and drawn in any colour. A line that fits is measured only whole, so moving the
 * hours measures nothing anew but the one title cut by their edge.
 */
internal class GuideTexts(private val measurer: TextMeasurer, private val style: TextStyle) {
    private val whole = LruCache<String, TextLayoutResult>(KEPT)
    private val cut = LruCache<Pair<String, Int>, TextLayoutResult>(KEPT)

    fun whole(text: String): TextLayoutResult =
        whole[text] ?: measurer.measure(text, style, maxLines = 1, softWrap = false).also { whole.put(text, it) }

    /** No wider than [room], with its "…" where it is cut. */
    fun fitted(text: String, room: Int): TextLayoutResult {
        val all = whole(text)
        if (all.size.width <= room) return all
        val key = text to room
        return cut[key] ?: measurer.measure(
            text, style,
            overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false,
            constraints = Constraints(maxWidth = room.coerceAtLeast(0)),
        ).also { cut.put(key, it) }
    }

    private companion object {
        /** A few screens of titles. */
        const val KEPT = 256
    }
}
