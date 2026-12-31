package tv.own.owntv.features.mobile.playlist

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.setup.displayText
import tv.own.owntv.core.sync.SyncActivityTracker
import tv.own.owntv.core.sync.SyncResult
import tv.own.owntv.core.sync.notLoadedText
import tv.own.owntv.core.util.classifySyncFailure

/** What to say of a refresh that brought nothing, or not everything; null when it went well or was stopped. */
internal fun SyncResult.trouble(res: Resources, online: Boolean): String? = when (this) {
    is SyncResult.Failed -> classifySyncFailure(message, online).displayText(res)
    is SyncResult.Success -> warnings.notLoadedText(res)
    SyncResult.Cancelled -> null
}

/** The playlists whose last refresh went wrong, with a line for each. On a phone there is no plate to say it. */
@Composable
internal fun refreshTroubles(): Map<Long, String> {
    val last by koinInject<SyncActivityTracker>().lastCompleted.collectAsStateWithLifecycle()
    val network = koinInject<ConnectivityObserver>()
    val res = LocalContext.current.resources
    val lines = remember { mutableStateMapOf<Long, String>() }
    LaunchedEffect(last) {
        val ended = last ?: return@LaunchedEffect
        val line = ended.result.trouble(res, network.isOnlineNow())
        if (line == null) lines.remove(ended.sourceId) else lines[ended.sourceId] = line
    }
    return lines
}
