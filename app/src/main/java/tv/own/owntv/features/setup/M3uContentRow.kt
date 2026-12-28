package tv.own.owntv.features.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.sync.M3uContent
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.ui.components.OwnTVIcon

/** What an M3U list holds: left to the app to tell, or said outright. OK changes it. */
@Suppress("FunctionNaming")
@Composable
internal fun M3uContentRow(
    value: M3uContent,
    onChange: (M3uContent) -> Unit,
    modifier: Modifier,
    help: (title: String, text: String) -> SettingHelp,
) {
    val title = stringResource(R.string.setup_m3u_content)
    val text = stringResource(R.string.setup_m3u_content_desc)
    val all = M3uContent.entries
    StageSettingRow(
        icon = OwnTVIcon.GRID,
        title = title,
        desc = text,
        value = SettingValue.Choice(value.label()),
        onClick = { onChange(all[(value.ordinal + 1) % all.size]) },
        modifier = modifier,
        help = help(title, text),
    )
}

/** Films come with their series: the app tells one from the other itself. */
@Composable
private fun M3uContent.label(): String = when (this) {
    M3uContent.AUTO -> stringResource(R.string.settings_auto)
    M3uContent.LIVE -> stringResource(R.string.setup_live_tv)
    M3uContent.MOVIES -> stringResource(R.string.setup_movies) + " + " + stringResource(R.string.setup_series)
    M3uContent.SERIES -> stringResource(R.string.setup_series)
}
