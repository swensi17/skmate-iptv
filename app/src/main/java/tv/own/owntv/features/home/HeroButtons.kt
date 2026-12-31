package tv.own.owntv.features.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import tv.own.owntv.ui.stage.LocalInkFocus
import tv.own.owntv.ui.theme.mpx

/**
 * The buttons over the picture of Home. On a light page the one under the cursor is dark, as on the page of a film:
 * the grey of a chosen line is the grey of the buttons beside it.
 */
@Suppress("FunctionNaming")
@Composable
internal fun HeroButtons(
    content: @Composable RowScope.() -> Unit,
) = CompositionLocalProvider(LocalInkFocus provides true) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(GAP.mpx), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private const val GAP = 14
