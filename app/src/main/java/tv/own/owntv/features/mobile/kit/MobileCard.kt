@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp

/** Rows that belong together, with their name over them, right on the page: a ground of their own would end in a block over the tabs. */
@Composable
internal fun MobileCard(title: String? = null, modifier: Modifier = Modifier, rows: @Composable ColumnScope.() -> Unit) {
    Column(modifier.widthIn(max = 720.dp).fillMaxWidth()) {
        if (title != null) MobileGroup(title)
        // The first row draws its line above itself: cut away here, there is nothing to part it from.
        Column(Modifier.fillMaxWidth().clipToBounds(), content = rows)
    }
}
