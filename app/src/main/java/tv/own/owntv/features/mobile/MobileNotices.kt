@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.ui.components.TvNotices

@Suppress("MagicNumber")
private val Fill = Color(0xF2202226)

/** The app's short messages, the same ones the TV shows in its corner. */
@Composable
internal fun MobileNotices(modifier: Modifier = Modifier) {
    Column(
        modifier.widthIn(max = 480.dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TvNotices.items.forEach { notice ->
            key(notice.id) {
                LaunchedEffect(Unit) {
                    delay(notice.millis)
                    TvNotices.items.remove(notice)
                }
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(Fill).padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(notice.title, style = MobileType.Body, color = Color.White)
                    notice.text?.let { Text(it, style = MobileType.Line, color = Color.White.copy(alpha = 0.7f)) }
                }
            }
        }
    }
}
