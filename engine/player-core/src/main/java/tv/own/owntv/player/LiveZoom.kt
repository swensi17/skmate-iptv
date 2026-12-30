package tv.own.owntv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.SettingsRepository

/**
 * The picture's shape on a live channel: the one from the settings, or the one the viewer chose on this very channel,
 * kept across launches. A channel left stretched does not stretch the next one. [scope] must be a single-threaded one.
 */
class LiveZoom(
    private val scope: CoroutineScope,
    base: Flow<ZoomMode>,
    private val remembered: suspend (key: String) -> ZoomMode?,
    private val remember: suspend (key: String, mode: ZoomMode) -> Unit,
) {
    private val _mode = MutableStateFlow(ZoomMode.FIT)
    val mode: StateFlow<ZoomMode> = _mode.asStateFlow()

    private var key: String? = null
    private var usual = ZoomMode.FIT

    /** This channel's shape is its own: a change in the settings does not touch it. */
    private var own = false

    init {
        scope.launch {
            base.collect {
                usual = it
                if (!own) _mode.value = it
            }
        }
    }

    /** A channel is opened: its own shape, or the usual one. Null: nothing to remember it by. */
    fun open(channel: String?) {
        if (channel != null && channel == key) return // the same channel again keeps what the viewer set on it
        key = channel
        own = false
        if (channel == null) { _mode.value = usual; return }
        scope.launch {
            // Read first, then changed once: the picture does not pass through the usual shape on the way to its own.
            val saved = remembered(channel)
            if (key != channel || own) return@launch // left, or already chosen by the viewer
            own = saved != null
            _mode.value = saved ?: usual
        }
    }

    /** For now only: nothing is remembered. */
    fun show(mode: ZoomMode) {
        own = true
        _mode.value = mode
    }

    /** Chosen by the viewer: this channel comes back with it. */
    fun choose(mode: ZoomMode) {
        show(mode)
        val channel = key ?: return
        scope.launch { remember(channel, mode) }
    }

    companion object {
        private fun named(name: String): ZoomMode? = ZoomMode.entries.firstOrNull { it.name == name }

        /** The one the live engine uses: the settings and the store that films use too. */
        fun of(scope: CoroutineScope, settings: SettingsRepository, prefs: PlaybackPrefsStore) = LiveZoom(
            scope = scope,
            base = settings.defaultZoom.map { named(it) ?: ZoomMode.FIT },
            remembered = { key -> prefs.prefsFor(key)?.zoomMode?.let(::named) },
            remember = { key, mode -> prefs.rememberZoom(key, mode.name) },
        )
    }
}
