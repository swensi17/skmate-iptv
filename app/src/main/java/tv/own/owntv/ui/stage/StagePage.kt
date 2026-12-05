package tv.own.owntv.ui.stage

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import tv.own.owntv.ui.theme.LocalBackground
import tv.own.owntv.ui.theme.LocalStagePalette

/*
 * A weak TV box redraws every pixel of a 1080p screen once per layer, and its GPU affords only a few
 * such passes a frame. The screen used to be filled five times before any row was drawn: the window, the
 * app's root, the shell, the shell's column and the Stage wash over them. Every one of the first four was
 * hidden under the next. The fills below are drawn only where nothing opaque covers them.
 */

/**
 * The shell's own fill: skipped when it is the page colour the app's root has already painted under it
 * and no picture lies between them (Glass leaves it transparent, the dark TV-box look paints its own grey).
 */
@Composable
internal fun Modifier.shellFill(shellBase: Color): Modifier {
    val sameAsRoot = shellBase == LocalStagePalette.current.page && !LocalBackground.current.showsPicture
    return if (shellBase.alpha == 0f || sameAsRoot) this else background(shellBase)
}

/**
 * The page under every section: the shell's fill, then the Stage wash. Without a picture behind it the
 * wash is opaque from edge to edge, and the fill under it would never be seen. The dark TV-box look has no
 * wash: its grey is the shell's own fill right under this column, so nothing is drawn twice.
 */
@Composable
internal fun Modifier.stagePage(shellBase: Color, darkTvBox: Boolean, accent: Color): Modifier {
    if (darkTvBox) return this
    val washOpaque = !LocalBackground.current.showsPicture
    val fill = if (washOpaque || shellBase.alpha == 0f) this else background(shellBase)
    return fill.stageBackground(accent)
}
