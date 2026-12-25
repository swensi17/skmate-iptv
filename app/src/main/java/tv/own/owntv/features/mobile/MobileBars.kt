@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.mobile.kit.MobileFitText
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.lowWindow
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.wholeRow
import tv.own.owntv.features.mobile.player.titles
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

private fun MainSection.icon(): OwnTVIcon = when (this) {
    MainSection.MOVIES -> OwnTVIcon.MOVIES
    MainSection.SERIES -> OwnTVIcon.SERIES
    MainSection.SETTINGS -> OwnTVIcon.SETTINGS
    else -> OwnTVIcon.LIVE_TV
}

private fun MainSection.title(): Int = if (this == MainSection.LIVE_TV) R.string.search_channels else labelRes

@Composable
internal fun MainSection.mobileTitle(): String = stringResource(title())

/** The ground of the bars; it goes on under the system's own bars. */
internal val barColor: Color
    @Composable
    @ReadOnlyComposable
    get() = StageColors.Ink.copy(alpha = 0.05f)

private const val WIDEST_TABS = 1.3f

/** Wider with a larger system font, or the longest name would not fit. */
internal val sideTabsWidth: Dp
    @Composable
    @ReadOnlyComposable
    get() = 88.dp * LocalDensity.current.fontScale.coerceIn(1f, WIDEST_TABS)

/** The sections under the thumb. */
@Composable
internal fun BottomTabs(tabs: List<MainSection>, selected: MainSection, onSelect: (MainSection) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        tabs.forEach { Tab(it, it == selected, { onSelect(it) }, Modifier.weight(1f)) }
    }
}

/** The same sections at the side, where a window is wider than it is tall. */
@Composable
internal fun SideTabs(tabs: List<MainSection>, selected: MainSection, onSelect: (MainSection) -> Unit) {
    MobileScroll(Modifier.width(sideTabsWidth).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
        tabs.forEach { Tab(it, it == selected, { onSelect(it) }, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun Tab(section: MainSection, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val ink = if (selected) mobileAccent else StageColors.Muted
    Column(
        modifier.wholeRow().heightIn(min = 60.dp).clickable(role = Role.Tab, onClick = onClick).semantics { this.selected = selected }
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(width = 56.dp, height = 30.dp).clip(CircleShape).background(if (selected) ink.copy(alpha = 0.16f) else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { OwnTVIcon(section.icon(), ink, Modifier.size(22.dp)) }
        MobileFitText(section.mobileTitle(), MobileType.Label, ink, Modifier.padding(top = 4.dp), least = 7.sp, align = TextAlign.Center)
    }
}

private const val PICTURE_RATIO = 16f / 9f

/** The player put away: its picture stands in the place this strip keeps for it, see [onSlot]. */
@Composable
internal fun MiniStrip(playback: MobilePlayback, onSlot: (Rect?) -> Unit) {
    val engine = playback.engine()
    val playing by engine.isPlaying.collectAsStateWithLifecycle()
    val titles = playback.titles()
    val low = lowWindow
    DisposableEffect(Unit) { onDispose { onSlot(null) } }
    Row(
        Modifier.fillMaxWidth().background(StageColors.Ink.copy(alpha = 0.05f)).clickable(onClick = playback::restore).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.padding(horizontal = 8.dp, vertical = if (low) 4.dp else 8.dp).height(if (low) 44.dp else 56.dp).aspectRatio(PICTURE_RATIO)
                .clip(RoundedCornerShape(8.dp)).onGloballyPositioned { onSlot(it.boundsInRoot()) },
        )
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(titles.title, style = MobileType.Row, color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            titles.line?.let { Text(it, style = MobileType.Line, color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        MobileIconButton(
            if (playing) OwnTVIcon.PAUSE else OwnTVIcon.PLAY, stringResource(if (playing) R.string.home_trending_pause else R.string.content_play),
            engine::togglePlayPause, filled = true,
        )
        MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.content_close), playback::close)
    }
}
