package tv.own.owntv.features.shell.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.theme.fontGrowth
import tv.own.owntv.ui.theme.mpx

/**
 * How a films or series page shares its height, in design pixels: a whole row of posters with its titles first, the
 * chosen film's headline over it gets what is left ([hero], 0 when that is too little for a name), and on a very low
 * screen the posters themselves are smaller.
 */
internal data class VodFit(val hero: Float, val poster: Float) {
    companion object {
        const val POSTER = 294f
        const val POSTER_RATIO = 1.5f

        /** Over the headline: the page's own title. */
        const val HEADER = 122f

        /** Under the toolbar, and then over the posters: what the chosen one's lift and ring take. */
        const val GRID_GAP = 8f
        const val RING = 20f

        /** The toolbar with those gaps, then under a poster the gap of its name, the lift and the screen's edge. */
        private const val TOOLS = VOD_TOOL_H + GRID_GAP + RING
        private const val UNDER_POSTER = 12f + 32f
        private const val TITLE_LINES = (17f + 16f) * 1.35f
        private const val LEAST_HERO = 90f
        private const val LEAST_POSTER = 150f

        fun of(height: Float, wantedHero: Float, font: Float): VodFit {
            val rest = height - HEADER - TOOLS - UNDER_POSTER - TITLE_LINES * font
            val hero = (rest - POSTER).coerceAtMost(wantedHero)
            return if (hero >= LEAST_HERO) {
                VodFit(hero, POSTER)
            } else {
                VodFit(0f, rest.coerceIn(LEAST_POSTER, POSTER))
            }
        }
    }
}

@Composable
internal fun vodFit(height: Dp, wantedHero: Dp): VodFit =
    VodFit.of(height / 1.mpx, wantedHero / 1.mpx, fontGrowth())

/** A column of a set height that leaves out, from the first that does not fit, what would be cut by its foot. */
@Suppress("FunctionNaming")
@Composable
internal fun WholeColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { parts, constraints ->
        val shown = ArrayList<Placeable>(parts.size)
        var taken = 0
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        for (part in parts) {
            val placed = part.measure(loose)
            if (taken + placed.height > constraints.maxHeight) break
            taken += placed.height
            shown += placed
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = 0
            shown.forEach { it.placeRelative(0, y); y += it.height }
        }
    }
}
