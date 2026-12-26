package tv.own.owntv.ui.stage

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextLayoutResult

/** The lines of a text that scrolls: a line, not the whole text, is what must not be cut. */
internal class TextLines {
    var layout: TextLayoutResult? by mutableStateOf(null)
        private set

    fun take(result: TextLayoutResult) {
        layout = result
    }
}
