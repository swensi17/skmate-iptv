@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.settings.SeekSteps
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.player.DragSpeed
import tv.own.owntv.features.mobile.player.GesturePrefs
import tv.own.owntv.features.mobile.player.PlayerAction
import tv.own.owntv.features.mobile.player.PlayerGesture
import tv.own.owntv.features.mobile.player.ScreenPrefs
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** What each touch on the picture does, every row with what it is told to do now. */
@Composable
internal fun MobileGestures(vm: SettingsViewModel, onBack: () -> Unit) {
    MobileFullPage(stringResource(R.string.mobile_gestures), onBack) {
        MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            GestureCard(R.string.mobile_gesture_tap, PlayerGesture.TAP_LEFT, PlayerGesture.TAP_CENTER, PlayerGesture.TAP_RIGHT)
            GestureCard(R.string.mobile_gesture_double, PlayerGesture.DOUBLE_LEFT, PlayerGesture.DOUBLE_CENTER, PlayerGesture.DOUBLE_RIGHT)
            GestureCard(R.string.mobile_gesture_swipe, PlayerGesture.SWIPE_LEFT, PlayerGesture.SWIPE_RIGHT)
            Note(R.string.mobile_gestures_air)
            GestureCard(R.string.mobile_gesture_updown, PlayerGesture.UP_DOWN_LEFT, PlayerGesture.UP_DOWN_CENTER, PlayerGesture.UP_DOWN_RIGHT)
            Note(R.string.mobile_gestures_full)
            MobileCard(modifier = Modifier.padding(top = 12.dp)) {
                ChoiceRow(
                    OwnTVIcon.SEEK_FORWARD, stringResource(R.string.settings_seek_step), vm.seekStepSec, SeekSteps.SEEK_CHOICES,
                    { stringResource(R.string.settings_live_buffer_seconds, it) }, onPick = vm::setSeekStepSec,
                )
                PickRow(OwnTVIcon.MOTION, stringResource(R.string.tel_drag_speed), ScreenPrefs.dragSpeed, DragSpeed.entries, { stringResource(it.label()) }, onPick = ScreenPrefs::dragAt)
            }
            if (GesturePrefs.changed) {
                MobileCard(modifier = Modifier.padding(top = 12.dp)) {
                    MobileRow(stringResource(R.string.mobile_gestures_reset), GesturePrefs::reset, icon = OwnTVIcon.REFRESH, touch = MobileHaptics.DONE)
                }
            }
        }
    }
}

@Composable
private fun GestureCard(@StringRes title: Int, vararg gestures: PlayerGesture) = MobileCard(stringResource(title)) {
    gestures.forEach { gesture ->
        val action = GesturePrefs.of(gesture)
        PickRow(action.icon(), stringResource(gesture.label()), action, gesture.options, { stringResource(it.label()) }) { GesturePrefs.set(gesture, it) }
    }
}

@Composable
private fun Note(@StringRes text: Int) = MobileText(
    stringResource(text), MobileType.Line, StageColors.Muted, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 8.dp),
)

private fun DragSpeed.label(): Int = when (this) {
    DragSpeed.SLOW -> R.string.motion_speed_slow
    DragSpeed.NORMAL -> R.string.motion_speed_normal
    DragSpeed.FAST -> R.string.motion_speed_fast
}

private fun PlayerGesture.label(): Int = when (this) {
    PlayerGesture.TAP_LEFT, PlayerGesture.DOUBLE_LEFT, PlayerGesture.UP_DOWN_LEFT -> R.string.mobile_zone_left
    PlayerGesture.TAP_CENTER, PlayerGesture.DOUBLE_CENTER, PlayerGesture.UP_DOWN_CENTER -> R.string.mobile_zone_center
    PlayerGesture.TAP_RIGHT, PlayerGesture.DOUBLE_RIGHT, PlayerGesture.UP_DOWN_RIGHT -> R.string.mobile_zone_right
    PlayerGesture.SWIPE_LEFT -> R.string.mobile_swipe_left
    PlayerGesture.SWIPE_RIGHT -> R.string.mobile_swipe_right
}

private val Labels = mapOf(
    PlayerAction.NOTHING to R.string.mobile_gesture_nothing,
    PlayerAction.CONTROLS to R.string.mobile_gesture_controls,
    PlayerAction.CHANNELS to R.string.content_channel_overlay_title,
    PlayerAction.PREVIOUS to R.string.player_previous_channel_in_list,
    PlayerAction.NEXT to R.string.player_next_channel_in_list,
    PlayerAction.PAUSE to R.string.home_trending_pause,
    PlayerAction.BACK to R.string.settings_remote_button_rewind,
    PlayerAction.FORWARD to R.string.settings_remote_button_fast_forward,
    PlayerAction.GUIDE to R.string.common_nav_guide_short,
    PlayerAction.WIND to R.string.mobile_gesture_wind,
    PlayerAction.SWITCH to R.string.mobile_gesture_switch,
    PlayerAction.VOLUME to R.string.player_tool_volume,
    PlayerAction.BRIGHTNESS to R.string.player_tool_brightness,
)

private val Icons = mapOf(
    PlayerAction.NOTHING to OwnTVIcon.CLOSE,
    PlayerAction.CONTROLS to OwnTVIcon.PLAY_CIRCLE,
    PlayerAction.CHANNELS to OwnTVIcon.LIST,
    PlayerAction.PREVIOUS to OwnTVIcon.SKIP_PREVIOUS,
    PlayerAction.NEXT to OwnTVIcon.SKIP_NEXT,
    PlayerAction.PAUSE to OwnTVIcon.PAUSE,
    PlayerAction.BACK to OwnTVIcon.SEEK_BACK,
    PlayerAction.FORWARD to OwnTVIcon.SEEK_FORWARD,
    PlayerAction.GUIDE to OwnTVIcon.EPG,
    PlayerAction.WIND to OwnTVIcon.HISTORY,
    PlayerAction.SWITCH to OwnTVIcon.CH_NAV,
    PlayerAction.VOLUME to OwnTVIcon.VOLUME_HIGH,
    PlayerAction.BRIGHTNESS to OwnTVIcon.SUN,
)

private fun PlayerAction.label(): Int = Labels.getValue(this)

private fun PlayerAction.icon(): OwnTVIcon = Icons.getValue(this)
