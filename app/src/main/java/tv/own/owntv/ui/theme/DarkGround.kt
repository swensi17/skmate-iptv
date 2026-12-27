package tv.own.owntv.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** What the dark theme's greys of the page and the panels turn into: black for OLED, or a coloured theme's ground. */
object DarkGround {
    /** The ground of the theme in use; null for the usual grey. */
    var colour by mutableStateOf<Color?>(null)

    /** [grey], a page or panel fill of the dark theme, in the theme in use, keeping its opacity. */
    fun fill(grey: Color): Color = shifted(grey, colour)

    /** The same for a [grey] that must stay above the page, the focus bar: on black it is left as it is. */
    fun raised(grey: Color): Color = if (colour == Color.Black) grey else fill(grey)

    /** On a coloured [ground] a grey keeps its step from the page's own; on black everything is black. */
    internal fun shifted(grey: Color, ground: Color?): Color = when (ground) {
        null -> grey
        Color.Black -> Color.Black.copy(alpha = grey.alpha)
        else -> Color(
            red = (ground.red + grey.red - PAGE.red).coerceIn(0f, 1f),
            green = (ground.green + grey.green - PAGE.green).coerceIn(0f, 1f),
            blue = (ground.blue + grey.blue - PAGE.blue).coerceIn(0f, 1f),
            alpha = grey.alpha,
        )
    }

    private val PAGE = Color(PAGE_ARGB)
}

/** The dark theme's page, the grey every other one is measured from. */
private const val PAGE_ARGB = 0xFF232629
