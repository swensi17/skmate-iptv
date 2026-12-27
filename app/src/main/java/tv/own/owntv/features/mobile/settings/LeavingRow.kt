@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import tv.own.owntv.R
import tv.own.owntv.features.mobile.away.allowCorner
import tv.own.owntv.features.mobile.away.hasCorner
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.HomePrefs
import tv.own.owntv.ui.theme.Leaving

/** What becomes of what plays once the app is left. Only the sound asks for notifications, and plays without them too. */
@Composable
internal fun LeavingRow() {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val options = Leaving.entries.filter { it != Leaving.WINDOW || context.hasCorner() }
    PickRow(
        OwnTVIcon.PIP, stringResource(R.string.away_title), HomePrefs.leaving.takeIf { it in options } ?: Leaving.STOP, options,
        { stringResource(it.label()) },
    ) { picked ->
        HomePrefs.choose(picked)
        if (picked == Leaving.WINDOW) context.allowCorner()
        val silent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (picked == Leaving.SOUND && silent) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

private fun Leaving.label(): Int = when (this) {
    Leaving.STOP -> R.string.away_stop
    Leaving.WINDOW -> R.string.settings_pip
    Leaving.SOUND -> R.string.player_audio_only_title
}
