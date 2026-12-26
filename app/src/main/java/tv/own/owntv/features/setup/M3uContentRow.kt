package tv.own.owntv.features.setup

import androidx.annotation.StringRes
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
        value = SettingValue.Choice(stringResource(value.labelRes)),
        onClick = { onChange(all[(value.ordinal + 1) % all.size]) },
        modifier = modifier,
        help = help(title, text),
    )
}

@get:StringRes
private val M3uContent.labelRes: Int
    get() = when (this) {
        M3uContent.AUTO -> R.string.settings_auto
        M3uContent.LIVE -> R.string.setup_live_tv
        M3uContent.MOVIES -> R.string.setup_movies
        M3uContent.SERIES -> R.string.setup_series
    }
