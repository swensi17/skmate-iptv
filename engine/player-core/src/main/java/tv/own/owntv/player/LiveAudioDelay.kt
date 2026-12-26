package tv.own.owntv.player

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.SettingsRepository

/**
 * How far the sound of a live channel is shifted against its picture: the viewer's "Audio sync" from the settings,
 * or the value remembered for this channel, moved by the player's own row, plus the extra of the output in use.
 *
 * It only keeps the numbers; the engine hands [totalUs] to its player whenever a channel has started (libVLC forgets
 * the shift with every new address) and whenever [onChange] is called. [scope] must be a single-threaded one.
 */
class LiveAudioDelay(
    private val scope: CoroutineScope,
    base: Flow<Int>,
    output: Flow<Int>,
    private val remembered: suspend (key: String) -> Int?,
    private val remember: suspend (key: String, ms: Int?) -> Unit,
    private val onChange: () -> Unit,
) {
    private val _ms = MutableStateFlow(0)

    /** What the player shows and moves; the output's own extra is not in it. */
    val ms: StateFlow<Int> = _ms.asStateFlow()

    private val _isRemembered = MutableStateFlow(false)
    val isRemembered: StateFlow<Boolean> = _isRemembered.asStateFlow()

    private var key: String? = null
    private var baseMs = 0

    @Volatile private var outputMs = 0

    init {
        scope.launch {
            base.collect {
                baseMs = it
                if (!_isRemembered.value) set(it)
            }
        }
        scope.launch {
            output.collect {
                outputMs = it
                onChange()
            }
        }
    }

    /** The whole shift in microseconds, positive for sound later; safe to read on any thread. */
    val totalUs: Long get() = (_ms.value + outputMs) * US_PER_MS

    /** A channel is opened: its own remembered shift, or the one from the settings. Null: nothing to remember it by. */
    fun open(channel: String?) {
        if (channel != null && channel == key) return // the same channel again keeps what the viewer set on it
        key = channel
        _isRemembered.value = false
        set(baseMs)
        if (channel == null) return
        scope.launch {
            val saved = remembered(channel) ?: return@launch
            if (key != channel || _ms.value != baseMs) return@launch // left, or already moved by the viewer
            _isRemembered.value = true
            set(saved)
        }
    }

    fun adjust(deltaMs: Int) {
        set((_ms.value + deltaMs).coerceIn(-LIMIT_MS, LIMIT_MS))
        if (_isRemembered.value) save(_ms.value)
    }

    /** Keeps the shift for this channel, or forgets it and goes back to the one from the settings. */
    fun toggleRemember() {
        if (key == null) return
        val keep = !_isRemembered.value
        _isRemembered.value = keep
        if (!keep) set(baseMs)
        save(if (keep) _ms.value else null)
    }

    private fun save(ms: Int?) {
        val channel = key ?: return
        scope.launch { remember(channel, ms) }
    }

    private fun set(ms: Int) {
        if (_ms.value == ms) return
        _ms.value = ms
        onChange()
    }

    companion object {
        /** As far as the settings row goes. */
        const val LIMIT_MS = 5_000
        private const val US_PER_MS = 1_000L

        /** The one the live engine uses: the settings and the store that films use too. */
        fun of(
            scope: CoroutineScope,
            context: Context,
            settings: SettingsRepository,
            prefs: PlaybackPrefsStore,
            onChange: () -> Unit,
        ): LiveAudioDelay {
            val snapshot = PlaybackSettings.of(settings)
            return LiveAudioDelay(
                scope = scope,
                base = snapshot.field { it.audioDelayMs },
                output = snapshot.outputAudioDelayMs(context),
                remembered = { prefs.prefsFor(it)?.audioDelayMs },
                remember = { key, ms -> prefs.rememberAudioDelay(key, ms) },
                onChange = onChange,
            )
        }
    }
}
