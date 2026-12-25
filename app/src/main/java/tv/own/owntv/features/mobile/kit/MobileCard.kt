@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.theme.StageColors

/** Rows that belong together, on a ground of their own, with their name over it. */
@Composable
internal fun MobileCard(title: String? = null, modifier: Modifier = Modifier, rows: @Composable ColumnScope.() -> Unit) {
    Column(modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (title == null) 8.dp else 0.dp)) {
        if (title != null) MobileGroup(title)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(StageColors.Ink.copy(alpha = 0.05f)).padding(vertical = 4.dp),
            content = rows,
        )
    }
}
