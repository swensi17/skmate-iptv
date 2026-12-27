@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileProblem
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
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
        TvNotices.items.filter { it.kind != FAILURE }.forEach { notice ->
            key(notice.id) {
                LaunchedEffect(Unit) {
                    delay(notice.millis)
                    TvNotices.items.remove(notice)
                }
                Row(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(Fill).semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f, fill = false).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(notice.title, style = MobileType.Body, color = Color.White)
                        notice.text?.let { Text(it, style = MobileType.Line, color = Color.White.copy(alpha = 0.7f)) }
                    }
                    notice.action?.let { NoticeAction(it) { TvNotices.items.remove(notice) } }
                }
            }
        }
    }
}

@Composable
private fun NoticeAction(action: TvNotices.Action, onUsed: () -> Unit) {
    val use = felt(MobileHaptics.PRESS) {
        onUsed()
        action.run()
    }
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = use).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Text(action.label, style = MobileType.Button, color = Color.White)
    }
}

private const val FAILURE = "mobile-failure"

/** Something did not work out: said in the middle of the window, see [MobileFailures]. */
internal fun showFailure(text: String) = TvNotices.show(text, kind = FAILURE)

@Composable
internal fun MobileFailures(modifier: Modifier = Modifier) {
    val notice = TvNotices.items.firstOrNull { it.kind == FAILURE } ?: return
    key(notice.id) { MobileProblem(notice.title, MobileArt.ARCHIVE, modifier) { TvNotices.items.remove(notice) } }
}
