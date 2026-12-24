package tv.own.owntv.features.recordings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** The way to the recordings from the places a recording is started or set up: a channel's menu and the settings. */
@Stable
internal class RecordingsDoor {
    /** What opening them does; the shell sets it. */
    var onOpen: () -> Unit = {}

    /** Plays the recording started last again, from the given moment in ms. */
    var replay: ((Long) -> Unit)? = null

    /** The viewer came back out of the recordings into the settings: the row that opened them takes focus. */
    var returning by mutableStateOf(false)

    fun open() = onOpen()
}

/** Null where there is no shell to open a screen in. */
internal val LocalRecordingsDoor = staticCompositionLocalOf<RecordingsDoor?> { null }
