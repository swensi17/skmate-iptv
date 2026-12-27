@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** A word wider than the row breaks by syllables, not at its last letter. */
private val LongWords = TextStyle(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)

/** One line of a list or a menu: an icon, a title with a line under it, and what stands at its end. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    line: String? = null,
    icon: OwnTVIcon? = null,
    lead: (@Composable () -> Unit)? = null,
    titleColor: Color = StageColors.Text,
    touch: MobileHaptics = MobileHaptics.TICK,
    onHold: (() -> Unit)? = null,
    inset: Boolean = icon != null,
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).lineAbove(if (inset) RowInset * 2 + IconSize else RowInset)
            .then(if (onClick != null) Modifier.combinedClickable(onLongClick = onHold, onClick = felt(touch, onClick)) else Modifier)
            .padding(horizontal = RowInset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, titleColor, Modifier.padding(end = RowInset).size(IconSize))
        lead?.invoke()
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MobileType.Row.copy(fontWeight = FontWeight.Normal).merge(LongWords), color = titleColor)
            if (!line.isNullOrBlank()) {
                Text(line, style = MobileType.Line, color = StageColors.Muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        end()
    }
}

/**
 * A hair line between a row and the one above, from where the words begin. It lies just over the row's own edge,
 * so the first row of a card or a list has none: there it is outside of the ground and clipped away.
 */
@Composable
private fun Modifier.lineAbove(inset: Dp): Modifier {
    val color = StageColors.Ink.copy(alpha = 0.1f)
    return drawBehind {
        val thick = LineWidth.toPx()
        val from = inset.toPx()
        val left = if (layoutDirection == LayoutDirection.Rtl) 0f else from
        drawRect(color, Offset(left, -thick), Size(size.width - from, thick))
    }
}

private val LineWidth = 0.8.dp
private val RowInset = 16.dp
private val IconSize = 24.dp

/** Says that the row opens something. */
@Composable
internal fun MobileChevron() {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    OwnTVIcon(OwnTVIcon.CHEVRON, StageColors.Dim, Modifier.size(18.dp).graphicsLayer { if (rtl) scaleX = -1f })
}

/** The name of a group of rows. */
@Composable
internal fun MobileGroup(title: String) {
    Text(
        title, style = MobileType.Button, color = StageColors.Muted,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

/** A row of a choice, with a check on the one in use. */
@Composable
internal fun MobileCheckRow(label: String, selected: Boolean, line: String? = null, lead: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val accent = mobileAccent
    MobileRow(label, onClick, line = line, lead = lead, titleColor = if (selected) accent else StageColors.Text) {
        if (selected) OwnTVIcon(OwnTVIcon.CHECK, accent, Modifier.size(22.dp))
    }
}
