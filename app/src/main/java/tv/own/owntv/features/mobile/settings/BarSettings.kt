@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.mobile.BarPrefs
import tv.own.owntv.features.mobile.BarRules
import tv.own.owntv.features.mobile.MobileTab
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSwitch
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

private const val LOCKED = 0.35f

/** Which buttons stand on the bottom bar and in what order. The bar itself is in sight under the page and changes at once. */
@Composable
internal fun MobileBarSettings(visible: Set<MainSection>, onBack: () -> Unit) {
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val isApart by settings.filmsApart.collectAsStateWithLifecycle(false)
    val shown = BarRules.shown(visible, BarPrefs.chosen)
    val all = BarRules.possible(visible)
    val rest = all - shown.toSet()
    MobileFullPage(stringResource(R.string.mobile_bar), onBack) {
        MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MobileText(
                stringResource(R.string.mobile_bar_count), MobileType.Line, StageColors.Muted,
                Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp),
            )
            MobileCard {
                shown.forEach { key(it) { ShownRow(it, shown, BarRules.icon(it, all)) } }
            }
            if (rest.isNotEmpty()) {
                MobileCard(modifier = Modifier.padding(top = 12.dp)) {
                    rest.forEach { key(it) { TurnRow(it, shown, BarRules.icon(it, all)) } }
                }
            }
            MobileCard(modifier = Modifier.padding(top = 12.dp)) {
                if (MainSection.KINO in visible) {
                    SwitchRow(OwnTVIcon.SERIES, stringResource(R.string.settings_nav_films_apart), isApart) { on ->
                        scope.launch { settings.setFilmsApart(on) }
                    }
                }
                SwitchRow(OwnTVIcon.TEXT_SIZE, stringResource(R.string.mobile_bar_labels), BarPrefs.labels, onChange = BarPrefs::showLabels)
                if (BarPrefs.chosen != null || !BarPrefs.labels) {
                    MobileRow(stringResource(R.string.mobile_gestures_reset), BarPrefs::reset, icon = OwnTVIcon.REFRESH, touch = MobileHaptics.DONE)
                }
            }
        }
    }
}

@Composable
private fun ShownRow(tab: MobileTab, shown: List<MobileTab>, icon: OwnTVIcon) = TurnRow(tab, shown, icon) {
    val at = shown.indexOf(tab)
    Step(OwnTVIcon.CHEVRON_UP, R.string.settings_row_menu_move_up, at > 0) { BarPrefs.choose(BarRules.moved(shown, tab, -1)) }
    Step(OwnTVIcon.CHEVRON_DOWN, R.string.settings_row_menu_move_down, at < shown.lastIndex) { BarPrefs.choose(BarRules.moved(shown, tab, 1)) }
}

/** The settings stay on the bar: their row has no switch and only moves. */
@Composable
private fun TurnRow(tab: MobileTab, shown: List<MobileTab>, icon: OwnTVIcon, steps: @Composable () -> Unit = {}) {
    val on = tab in shown
    val can = BarRules.canTurn(shown, tab)
    MobileRow(
        stringResource(tab.label), if (can) ({ BarPrefs.choose(BarRules.turned(shown, tab)) }) else null, icon = icon,
        touch = if (on) MobileHaptics.OFF else MobileHaptics.ON,
    ) {
        steps()
        if (tab != MobileTab.SETTINGS) {
            Box(Modifier.graphicsLayer { alpha = if (can) 1f else LOCKED }) { MobileSwitch(on) }
        }
    }
}

@Composable
private fun Step(icon: OwnTVIcon, label: Int, enabled: Boolean, onClick: () -> Unit) =
    MobileIconButton(icon, stringResource(label), { if (enabled) onClick() }, tint = if (enabled) StageColors.Text else StageColors.Text.copy(alpha = LOCKED))
