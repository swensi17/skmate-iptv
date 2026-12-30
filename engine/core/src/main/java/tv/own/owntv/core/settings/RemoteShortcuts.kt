package tv.own.owntv.core.settings

import android.view.KeyEvent

enum class RemoteShortcutAction {
    OPEN_HOME,
    OPEN_LIVE_TV,
    OPEN_MOVIES,
    OPEN_SERIES,
    OPEN_LIBRARY,
    OPEN_RECORDINGS,
    OPEN_GUIDE,
    OPEN_SEARCH,
    OPEN_SETTINGS,
    OPEN_PROFILE_SWITCHER,
    OPEN_PLAYLIST_SWITCHER,
    CONTINUE_LAST_WATCHED,
    FOCUS_NOW_PLAYING,
    EXPAND_NOW_PLAYING,
    ENTER_MINI_PLAYER,
    ENTER_AUDIO_MODE,
    PLAY_PAUSE,
    PAGE_TOWARD_FIRST,
    PAGE_TOWARD_LAST,
    JUMP_TO_FIRST,
    JUMP_TO_LAST,
    RETURN_TO_LIVE,
    PREVIOUS_CHANNEL,
    OPEN_SUBTITLE_CONTROLS,
    OPEN_AUDIO_CONTROLS,
    OPEN_ASPECT_CONTROLS,
    TOGGLE_PLAYBACK_INFO,
    OPEN_CHANNEL_LIST,
    OPEN_HISTORY,

    /** The programme and the archive of the channel, over the picture or beside the list for the row in focus. */
    OPEN_CHANNEL_GUIDE,
    SHOW_CHANNEL_INFO,
    SHOW_DESCRIPTION,
    NEXT_CHANNEL,

    /** One up in the list; [PREVIOUS_CHANNEL] is the one watched before. */
    PREVIOUS_IN_LIST,
    REWIND,
    FAST_FORWARD,
    RESTART_CHANNEL,
    TOGGLE_FAVORITE,
    TOGGLE_RECORDING,
    OPEN_QUALITY_CONTROLS,
    OPEN_SLEEP_TIMER,
    OPEN_MULTIVIEW,
    TOGGLE_MUTE,
    VOLUME_UP,
    VOLUME_DOWN,
    ;

    /** Moves through a list; full screen has no list, so a key with such a job keeps its usual one there. */
    val isPaging: Boolean
        get() = this == PAGE_TOWARD_FIRST || this == PAGE_TOWARD_LAST || this == JUMP_TO_FIRST || this == JUMP_TO_LAST
}

enum class RemoteShortcutPress { SHORT, LONG }

data class RemoteShortcutBinding(
    val keyCode: Int,
    val press: RemoteShortcutPress,
    val action: RemoteShortcutAction,
) {
    val id: String get() = "$keyCode:${press.name}"
}

object RemoteShortcutBindings {
    private const val SEPARATOR = '|'

    /** Actions saved under an older name, on this TV or in a backup: the button keeps opening the recordings. */
    private val RENAMED = mapOf("OPEN_DOWNLOADS" to RemoteShortcutAction.OPEN_RECORDINGS.name)

    val defaults: List<RemoteShortcutBinding> = listOf(
        RemoteShortcutBinding(KeyEvent.KEYCODE_CHANNEL_UP, RemoteShortcutPress.SHORT, RemoteShortcutAction.PAGE_TOWARD_FIRST),
        RemoteShortcutBinding(KeyEvent.KEYCODE_CHANNEL_DOWN, RemoteShortcutPress.SHORT, RemoteShortcutAction.PAGE_TOWARD_LAST),
        RemoteShortcutBinding(KeyEvent.KEYCODE_MEDIA_REWIND, RemoteShortcutPress.SHORT, RemoteShortcutAction.PAGE_TOWARD_FIRST),
        RemoteShortcutBinding(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, RemoteShortcutPress.SHORT, RemoteShortcutAction.PAGE_TOWARD_LAST),
        RemoteShortcutBinding(KeyEvent.KEYCODE_CHANNEL_UP, RemoteShortcutPress.LONG, RemoteShortcutAction.JUMP_TO_FIRST),
        RemoteShortcutBinding(KeyEvent.KEYCODE_CHANNEL_DOWN, RemoteShortcutPress.LONG, RemoteShortcutAction.JUMP_TO_LAST),
        RemoteShortcutBinding(KeyEvent.KEYCODE_MEDIA_REWIND, RemoteShortcutPress.LONG, RemoteShortcutAction.JUMP_TO_FIRST),
        RemoteShortcutBinding(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, RemoteShortcutPress.LONG, RemoteShortcutAction.JUMP_TO_LAST),
        // The remote's own "last channel" key, where it has one. Factory default only: a list the user
        // has edited is theirs, so it is not merged in — they can assign it in Remote shortcuts.
        RemoteShortcutBinding(KeyEvent.KEYCODE_LAST_CHANNEL, RemoteShortcutPress.SHORT, RemoteShortcutAction.PREVIOUS_CHANNEL),
    )

    fun encode(bindings: Collection<RemoteShortcutBinding>): Set<String> =
        bindings.mapTo(linkedSetOf()) { "${it.keyCode}$SEPARATOR${it.press.name}$SEPARATOR${it.action.name}" }

    fun decode(values: Collection<String>): List<RemoteShortcutBinding> = values.mapNotNull { value ->
        val parts = value.split(SEPARATOR)
        if (parts.size != 3) return@mapNotNull null
        val keyCode = parts[0].toIntOrNull() ?: return@mapNotNull null
        val press = runCatching { RemoteShortcutPress.valueOf(parts[1]) }.getOrNull() ?: return@mapNotNull null
        val name = RENAMED[parts[2]] ?: parts[2]
        val action = runCatching { RemoteShortcutAction.valueOf(name) }.getOrNull() ?: return@mapNotNull null
        RemoteShortcutBinding(keyCode, press, action)
    }.distinctBy(RemoteShortcutBinding::id)

    fun replace(
        bindings: Collection<RemoteShortcutBinding>,
        binding: RemoteShortcutBinding,
    ): List<RemoteShortcutBinding> = bindings.filterNot { it.id == binding.id } + binding

    /**
     * What [keyCode] does in a list. Many boxes' remotes send Page Up / Page Down for their CH+ / CH-: with no job of
     * their own these keys page as the channel keys do.
     */
    fun inList(bindings: Collection<RemoteShortcutBinding>, keyCode: Int): List<RemoteShortcutBinding> {
        val own = bindings.filter { it.keyCode == keyCode }
        val channelKey = CHANNEL_KEY_OF[keyCode]?.takeIf { own.isEmpty() }
        return own + bindings.filter { it.keyCode == channelKey && it.action.isPaging }
    }

    /** What [keyCode] does outside the lists: its jobs, paging aside. */
    fun outsideList(bindings: Collection<RemoteShortcutBinding>, keyCode: Int): List<RemoteShortcutBinding> =
        bindings.filter { it.keyCode == keyCode && !it.action.isPaging }

    private val CHANNEL_KEY_OF = mapOf(
        KeyEvent.KEYCODE_PAGE_UP to KeyEvent.KEYCODE_CHANNEL_UP,
        KeyEvent.KEYCODE_PAGE_DOWN to KeyEvent.KEYCODE_CHANNEL_DOWN,
    )

    fun isProtectedKey(keyCode: Int): Boolean = keyCode in protectedKeys

    private val protectedKeys = buildSet {
        add(KeyEvent.KEYCODE_UNKNOWN)
        add(KeyEvent.KEYCODE_BACK)
        add(KeyEvent.KEYCODE_HOME)
        add(KeyEvent.KEYCODE_POWER)
        add(KeyEvent.KEYCODE_TV_INPUT)
        add(KeyEvent.KEYCODE_DPAD_UP)
        add(KeyEvent.KEYCODE_DPAD_DOWN)
        add(KeyEvent.KEYCODE_DPAD_LEFT)
        add(KeyEvent.KEYCODE_DPAD_RIGHT)
        add(KeyEvent.KEYCODE_DPAD_CENTER)
        add(KeyEvent.KEYCODE_ENTER)
        add(KeyEvent.KEYCODE_NUMPAD_ENTER)
        add(KeyEvent.KEYCODE_ESCAPE)
        add(KeyEvent.KEYCODE_BUTTON_A)
        add(KeyEvent.KEYCODE_VOLUME_UP)
        add(KeyEvent.KEYCODE_VOLUME_DOWN)
        add(KeyEvent.KEYCODE_VOLUME_MUTE)
        add(KeyEvent.KEYCODE_MUTE)
    }
}
