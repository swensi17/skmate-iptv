@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import tv.own.owntv.ui.theme.LocalStagePalette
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

/** Each section keeps a colour of its own. */
@Suppress("MagicNumber")
private fun MainSection.hue(): Color = when (this) {
    MainSection.MOVIES -> Color(0xFFF2A01E)
    MainSection.SERIES -> Color(0xFF9A6BF2)
    MainSection.SETTINGS -> Color(0xFF22B08A)
    else -> Color(0xFF2E9BF5)
}

private val PanelShape = RoundedCornerShape(26.dp)

/** The plate the sections and the strip of the player lie on, apart from the edges of the window. */
@Composable
internal fun Modifier.mobilePanel(): Modifier {
    val palette = LocalStagePalette.current
    val fill = if (palette.isLight) Color.White else palette.ink.copy(alpha = 0.09f).compositeOver(palette.page)
    return shadow(if (palette.isLight) 8.dp else 0.dp, PanelShape).clip(PanelShape).background(fill)
        .border(1.dp, palette.ink.copy(alpha = 0.07f), PanelShape)
}

private const val WIDEST_TABS = 1.3f

/** Wider with a larger system font, or the longest name would not fit. */
internal val sideTabsWidth: Dp
    @Composable
    @ReadOnlyComposable
    get() = 88.dp * LocalDensity.current.fontScale.coerceIn(1f, WIDEST_TABS)

/** The sections under the thumb. */
@Composable
internal fun BottomTabs(tabs: List<MainSection>, selected: MainSection, onSelect: (MainSection) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        tabs.forEach { Tab(it, it == selected, { onSelect(it) }, Modifier.weight(1f)) }
    }
}

/** The same sections at the side, where a window is wider than it is tall. */
@Composable
internal fun SideTabs(tabs: List<MainSection>, selected: MainSection, onSelect: (MainSection) -> Unit) {
    MobileScroll(Modifier.width(sideTabsWidth).padding(horizontal = 6.dp).mobilePanel().padding(vertical = 4.dp)) {
        tabs.forEach { Tab(it, it == selected, { onSelect(it) }, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun Tab(section: MainSection, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val hue = section.hue()
    val size = if (selected) 32.dp else 28.dp
    Column(
        modifier.wholeRow().heightIn(min = 60.dp).clickable(role = Role.Tab, onClick = onClick).semantics { this.selected = selected }
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        // One height for both sizes: the names stay on one line.
        Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size).background(hue.copy(alpha = if (selected) 0.3f else 0.16f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                OwnTVIcon(section.icon(), hue, Modifier.size(if (selected) 24.dp else 20.dp))
            }
        }
        MobileFitText(
            section.mobileTitle(), if (selected) MobileType.Label.copy(fontWeight = FontWeight.Bold) else MobileType.Label,
            if (selected) mobileAccent else StageColors.Muted, Modifier.padding(top = 3.dp), least = 7.sp, align = TextAlign.Center,
        )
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
        Modifier.fillMaxWidth().clickable(onClick = playback::restore).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.padding(horizontal = 12.dp, vertical = if (low) 4.dp else 8.dp).height(if (low) 44.dp else 56.dp).aspectRatio(PICTURE_RATIO)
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
