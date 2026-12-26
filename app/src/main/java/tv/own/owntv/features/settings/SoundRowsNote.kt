package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R

/** Above the sound rows: what plays through the film engine follows all of them, a live channel only the sync. */
@Suppress("FunctionNaming")
@Composable
internal fun SoundRowsNote() {
    StageSettingsNote(
        stringResource(R.string.settings_sound_where),
        stringResource(R.string.settings_sound_where_description),
    )
}
