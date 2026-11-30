package tv.own.owntv.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The "Black (OLED)" theme: the dark theme with its greys of the page and the panels turned truly black. */
object OledTheme {
    var on by mutableStateOf(false)

    /** [grey], a page or panel fill of the dark theme: black while the OLED theme is on, keeping its opacity. */
    fun fill(grey: Color): Color = if (on) Color.Black.copy(alpha = grey.alpha) else grey
}
