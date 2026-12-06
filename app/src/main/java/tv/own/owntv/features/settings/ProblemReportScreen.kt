package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.ui.components.OwnTVIcon

private const val REPORT_ROWS = 3

/** Settings › App › Problem report: what goes in, send by hand and get a code, or save to a file. */
@Suppress("FunctionNaming")
@Composable
fun ProblemReportScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rowsFocus.requestFocus() } }
    val sendingLabel = stringResource(R.string.report_sending)
    val sendLabel = stringResource(R.string.report_send)
    val failed = stringResource(R.string.report_failed)
    val saveFailed = stringResource(R.string.report_save_failed)
    val savedFmt = stringResource(R.string.report_saved, "%s")
    val codeFmt = stringResource(R.string.report_code, "%s")
    StageFullPage(
        parents = listOf(stringResource(R.string.settings_group_app)),
        title = stringResource(R.string.report_title),
        count = pluralStringResource(R.plurals.settings_setting_count, REPORT_ROWS, REPORT_ROWS),
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
    ) {
        StageSettingRow(
            OwnTVIcon.INFO, stringResource(R.string.report_what), stringResource(R.string.report_what_desc),
            SettingValue.Action(stringResource(R.string.report_what_short)), onClick = {},
        )
        StageSettingRow(
            OwnTVIcon.SEND, stringResource(R.string.report_send), stringResource(R.string.report_send_desc),
            SettingValue.Action(
                when {
                    sending -> sendingLabel
                    else -> result ?: sendLabel
                },
            ),
            enabled = !sending,
            onClick = {
                // One report, one code: pressing again while the code is on screen sends nothing new.
                if (result == null || result == failed) {
                    sending = true
                    scope.launch {
                        val code = withContext(Dispatchers.IO) { ProblemReport.send(ProblemReport.text(context)) }
                        result = code?.let { codeFmt.format(it) } ?: failed
                        sending = false
                    }
                }
            },
        )
        StageSettingRow(
            OwnTVIcon.DOWNLOADS, stringResource(R.string.report_save), stringResource(R.string.report_save_desc),
            SettingValue.Action(saved ?: stringResource(R.string.report_save)),
            onClick = {
                scope.launch {
                    val path = withContext(Dispatchers.IO) { PlaybackErrorLog.export(context) }
                    saved = path?.let { savedFmt.format(it) } ?: saveFailed
                }
            },
        )
    }
}
