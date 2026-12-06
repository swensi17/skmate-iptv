package tv.own.owntv.core.mcp

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Runs the MCP link while the user keeps it on: asks for a session, shows its address, waits for AI calls and runs
 * them through [McpTools]. Off by default; the choice and the session are kept so the same address works after a
 * restart. Turning it off closes the session at the service, and the old address stops working.
 */
class McpController(
    context: Context,
    settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val koin: org.koin.core.Koin,
) {
    private val ui: tv.own.owntv.core.uispec.UiSpecStore by lazy { koin.get() }

    sealed interface State {
        data object Off : State
        data object Starting : State

        /** Session is up and [url] is ready to give to an AI client; [connected] once a client has called it. */
        data class Ready(val url: String, val connected: Boolean) : State

        /** The service cannot be reached; it keeps trying. */
        data class Offline(val url: String?) : State
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val applier = ThemeApplier(context, settings)
    private val tools = McpTools(applier, scope, McpFull(context.applicationContext, settings, scope, koin, applier)) { fullAccess }
    private val mutableState = MutableStateFlow<State>(State.Off)
    private var job: Job? = null
    private var session: McpLink.Session? = null

    val state: StateFlow<State> = mutableState.asStateFlow()

    val enabled: Boolean get() = prefs.getBoolean(KEY_ON, false)

    /** "Full access": an AI client may also change playlists, channels and all settings. Off until the user turns it on. */
    var fullAccess: Boolean
        get() = prefs.getBoolean(KEY_FULL, false)
        set(value) { prefs.edit().putBoolean(KEY_FULL, value).apply() }

    /** Call at app start: resumes the link when the user left it on. */
    fun resume() {
        if (enabled) start()
    }

    fun start() {
        if (job?.isActive == true) return
        prefs.edit().putBoolean(KEY_ON, true).apply()
        mutableState.value = State.Starting
        job = scope.launch { run() }
    }

    /** Switches the link off for good: the session is closed and its address stops working. */
    fun stop() {
        prefs.edit().putBoolean(KEY_ON, false).putBoolean(KEY_FULL, false).apply()
        job?.cancel()
        job = null
        val old = session ?: restored()
        session = null
        prefs.edit().remove(KEY_ID).remove(KEY_SECRET).remove(KEY_URL).remove(KEY_UNTIL).apply()
        mutableState.value = State.Off
        scope.launch {
            tools.stop()
            old?.let { McpLink.close(it) }
        }
    }

    /** A new address: the old one stops working (for when the address was shown to someone it should not be). */
    fun renew() {
        stop()
        start()
    }

    /** Puts the look and the screen layout back to what they were before the last change from an AI client. */
    suspend fun revert(): Boolean {
        val look = applier.revert()
        val layout = ui.revert()
        return look || layout
    }

    fun canRevert(): Boolean = applier.hasPrevious() || ui.hasPrevious()

    /** The screens the assistant arranged are not the standard ones. */
    fun layoutChanged(): Boolean = !ui.isStandard()

    /** Back to the standard screens; Restore brings the arrangement back. */
    fun resetLayout() = ui.reset()

    @Suppress("TooGenericExceptionCaught")
    private suspend fun run() {
        var failures = 0
        while (true) {
            try {
                val s = session ?: restored()?.takeIf { it.untilMs - System.currentTimeMillis() > MIN_LEFT_MS }
                    ?: McpLink.open()?.also { save(it) }
                if (s == null) {
                    mutableState.value = State.Offline(null)
                    delay(backoff(++failures))
                    continue
                }
                session = s
                // The address is usable as soon as the session exists; the first held poll can take half a minute.
                if (mutableState.value !is State.Ready) mutableState.value = State.Ready(s.url, false)
                val poll = McpLink.poll(s)
                failures = 0
                when (poll) {
                    is McpLink.Poll.Gone -> {
                        session = null
                        clearSession()
                        mutableState.value = State.Starting
                    }
                    is McpLink.Poll.Idle -> mutableState.value = State.Ready(s.url, poll.aiSeenSecondsAgo != null)
                    is McpLink.Poll.Got -> {
                        mutableState.value = State.Ready(s.url, true)
                        val answer = tools.call(poll.call.tool, poll.call.args)
                        McpLink.answer(s, poll.call.id, answer)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.value = State.Offline(session?.url)
                delay(backoff(++failures))
            }
        }
    }

    private fun backoff(failures: Int): Long = (BACKOFF_STEP_MS * failures).coerceAtMost(BACKOFF_MAX_MS)

    private fun save(s: McpLink.Session) {
        prefs.edit().putString(KEY_ID, s.id).putString(KEY_SECRET, s.secret).putString(KEY_URL, s.url)
            .putLong(KEY_UNTIL, s.untilMs).apply()
    }

    private fun clearSession() {
        prefs.edit().remove(KEY_ID).remove(KEY_SECRET).remove(KEY_URL).remove(KEY_UNTIL).apply()
    }

    private fun restored(): McpLink.Session? {
        val id = prefs.getString(KEY_ID, null) ?: return null
        val secret = prefs.getString(KEY_SECRET, null) ?: return null
        val url = prefs.getString(KEY_URL, null) ?: return null
        return McpLink.Session(id, secret, url, prefs.getLong(KEY_UNTIL, 0L))
    }

    private companion object {
        const val PREFS = "mcp_link"
        const val KEY_ON = "on"
        const val KEY_FULL = "full"
        const val KEY_ID = "id"
        const val KEY_SECRET = "secret"
        const val KEY_URL = "url"
        const val KEY_UNTIL = "until"
        const val MIN_LEFT_MS = 60_000L
        const val BACKOFF_STEP_MS = 5_000L
        const val BACKOFF_MAX_MS = 60_000L
    }
}
