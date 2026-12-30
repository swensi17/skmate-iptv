@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.TouchForce
import tv.own.owntv.features.mobile.kit.TouchPrefs
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.MotionPrefs

/** What moves and how fast, and how strong the phone answers a touch. */
@Composable
internal fun MobileMotionSettings(vm: SettingsViewModel, onBack: () -> Unit) {
    val level by vm.animationLevel.collectAsStateWithLifecycle()
    val on = level != AnimationLevel.OFF
    val feel = rememberTouch()
    MobileFullPage(stringResource(R.string.mobile_motion), onBack) {
        MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MobileCard {
                SwitchRow(OwnTVIcon.MOTION, stringResource(R.string.settings_animations), on) { vm.setAnimationLevel(if (it) AnimationLevel.FULL else AnimationLevel.OFF) }
                if (on) {
                    PickRow(
                        OwnTVIcon.CLOCK, stringResource(R.string.settings_motion_speed), MotionPrefs.speed, MotionPrefs.Speed.entries, { stringResource(it.label()) },
                        onPick = MotionPrefs::pickSpeed,
                    )
                    MotionPrefs.Part.entries.forEach { part ->
                        SwitchRow(part.icon(), stringResource(part.label()), MotionPrefs.isOn(part)) { MotionPrefs.turn(part, it) }
                    }
                }
            }
            MobileCard(modifier = Modifier.padding(top = 12.dp)) {
                PickRow(OwnTVIcon.PHONE, stringResource(R.string.mobile_vibration), TouchPrefs.force, TouchForce.entries, { stringResource(it.label()) }) {
                    TouchPrefs.set(it)
                    feel(MobileHaptics.DONE)
                }
            }
        }
    }
}

private fun MotionPrefs.Speed.label(): Int = when (this) {
    MotionPrefs.Speed.FAST -> R.string.motion_speed_fast
    MotionPrefs.Speed.NORMAL -> R.string.motion_speed_normal
    MotionPrefs.Speed.SLOW -> R.string.motion_speed_slow
}

private fun MotionPrefs.Part.label(): Int = when (this) {
    MotionPrefs.Part.PLAYER -> R.string.mobile_motion_player
    MotionPrefs.Part.PAGES -> R.string.mobile_motion_pages
    MotionPrefs.Part.PRESS -> R.string.mobile_motion_press
    MotionPrefs.Part.FAVOURITE -> R.string.content_category_favorites
}

private fun MotionPrefs.Part.icon(): OwnTVIcon = when (this) {
    MotionPrefs.Part.PLAYER -> OwnTVIcon.PLAY_CIRCLE
    MotionPrefs.Part.PAGES -> OwnTVIcon.LAYERS
    MotionPrefs.Part.PRESS -> OwnTVIcon.LIST
    MotionPrefs.Part.FAVOURITE -> OwnTVIcon.FAVORITE
}

private fun TouchForce.label(): Int = when (this) {
    TouchForce.OFF -> R.string.mobile_vibration_off
    TouchForce.LIGHT -> R.string.mobile_vibration_light
    TouchForce.MEDIUM -> R.string.mobile_vibration_medium
    TouchForce.STRONG -> R.string.mobile_vibration_strong
}
