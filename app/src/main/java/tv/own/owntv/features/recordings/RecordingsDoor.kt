package tv.own.owntv.features.recordings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** The way to the recordings from the places a recording is started or set up: a channel's menu and the settings. */
@Stable
internal class RecordingsDoor(val open: () -> Unit) {
    /** The viewer came back out of the recordings into the settings: the row that opened them takes focus. */
    var returning by mutableStateOf(false)
}

/** Null where there is no shell to open a screen in. */
internal val LocalRecordingsDoor = staticCompositionLocalOf<RecordingsDoor?> { null }
