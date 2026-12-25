@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** A word wider than the row breaks by syllables, not at its last letter. */
private val LongWords = TextStyle(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)

/** One line of a list or a menu: an icon, a title with a line under it, and what stands at its end. */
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
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.wholeRow().fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = felt(touch, onClick)) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) RowIcon(icon, titleColor)
        lead?.invoke()
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MobileType.Row.merge(LongWords), color = titleColor)
            if (!line.isNullOrBlank()) {
                Text(line, style = MobileType.Line, color = StageColors.Muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        end()
    }
}

/** The icon of a row, on a tile of its own: the eye finds the row by it. */
@Composable
private fun RowIcon(icon: OwnTVIcon, tint: Color) {
    Box(
        Modifier.padding(end = 14.dp).size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(icon, tint, Modifier.size(20.dp))
    }
}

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
        modifier = Modifier.wholeRow().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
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
