package tv.own.owntv.player

import tv.own.owntv.core.player.PlaybackPrefsStore

/**
 * Which sound and which subtitles an item starts with, once the engine knows the stream's tracks: one rule for all
 * three engines. A track's id changes between openings, so a pick is kept in words ([choiceOf]).
 */
internal object TrackMemory {
    private val LANGUAGE_AND_NAME = Regex("""([A-Za-z]{2,3}(?:-[A-Za-z0-9-]+)?)\|(.+)""")
    private val LANGUAGE = Regex("[A-Za-z]{2,3}(?:-[A-Za-z0-9-]+)?")

    /** How a sound track the viewer picked is remembered: "rus|Dubbing", its name, or its place ("#2") without one. */
    fun choiceOf(track: TrackOption): String = if (track.hasLanguage()) "${track.lang}|${track.name()}" else track.name()

    /** The language inside a [choiceOf]; null when it says none. */
    fun languageOf(choice: String): String? =
        LANGUAGE_AND_NAME.matchEntire(choice)?.groupValues?.get(1) ?: choice.takeIf(LANGUAGE::matches)

    /**
     * The sound track to switch to, null to leave the stream's own. First the one [remembered] for this channel or
     * film, else one in the language [wish] ([audioPreference]). A commentary is never taken for the viewer.
     */
    fun audioToSelect(tracks: List<TrackOption>, remembered: String?, wish: String): TrackOption? {
        val own = remembered?.takeIf { it.isNotBlank() }?.let { remembered(tracks, it) }
        return (own ?: wished(tracks, wish))?.takeIf { !it.selected }
    }

    /** The viewer's own pick among [tracks], or null when the stream no longer has it. */
    fun remembered(tracks: List<TrackOption>, choice: String): TrackOption? {
        tracks.firstOrNull { it.name().equals(choice, ignoreCase = true) }?.let { return it }
        val (language, name) = LANGUAGE_AND_NAME.matchEntire(choice)?.destructured ?: return inWords(tracks, choice)
        return tracks.firstOrNull { it.speaks(language) && it.name().equals(name, ignoreCase = true) }
            ?: speaking(tracks, language)
    }

    /** A language alone (kept by older versions), or a name another engine gave: "Track 2 - [Russian]". */
    private fun inWords(tracks: List<TrackOption>, choice: String): TrackOption? =
        if (LANGUAGE.matches(choice)) speaking(tracks, choice)
        else tracks.firstOrNull { !it.isCommentary() && it.hasLanguage() && titleNames(choice, it.lang.orEmpty()) }

    private fun speaking(tracks: List<TrackOption>, language: String): TrackOption? {
        val all = tracks.filter { !it.isCommentary() && it.speaks(language) }
        return all.firstOrNull { it.selected } ?: all.firstOrNull { it.playable } ?: all.firstOrNull()
    }

    private fun wished(tracks: List<TrackOption>, wish: String): TrackOption? {
        if (wish.isBlank()) return null
        speaking(tracks, wish)?.takeIf { it.selected || it.playable }?.let { return it }
        // The engine, asked for the language, took the only one there is: a commentary. Back to the stream's own sound.
        val commentary = tracks.any { it.selected && it.isCommentary() && it.speaks(wish) }
        return if (commentary) tracks.firstOrNull { it.playable && !it.isCommentary() } else null
    }

    private fun TrackOption.name(): String = label.ifBlank { "#${typeIndex + 1}" }
    private fun TrackOption.hasLanguage(): Boolean = !lang.isNullOrBlank() && !lang.equals("und", ignoreCase = true)

    /** By its own language, else, with none in the stream, by the words of its name. */
    private fun TrackOption.speaks(wanted: String): Boolean =
        if (hasLanguage()) subtitleLanguageMatches(wanted, lang) else titleNames(label, wanted)

    sealed interface SubtitleAction {
        data object None : SubtitleAction
        data object Off : SubtitleAction
        data class Select(val track: TrackOption) : SubtitleAction
    }

    /**
     * What to do with subtitles. [allowImage] is false where a bitmap subtitle would cost an engine
     * handoff (mpv VOD) or cannot be drawn at all (mpv live) — a remembered choice never triggers that.
     */
    fun subtitleAction(tracks: List<TrackOption>, choice: String?, allowImage: Boolean): SubtitleAction {
        if (choice.isNullOrBlank()) return SubtitleAction.None
        if (choice == PlaybackPrefsStore.SUBTITLES_OFF) {
            return if (tracks.any { it.selected }) SubtitleAction.Off else SubtitleAction.None
        }
        if (tracks.any { it.selected && subtitleLanguageMatches(choice, it.lang) }) return SubtitleAction.None
        val track = tracks.firstOrNull { subtitleLanguageMatches(choice, it.lang) && (allowImage || !it.image) }
        return track?.let { SubtitleAction.Select(it) } ?: SubtitleAction.None
    }

    /**
     * The same for live on libVLC, whose tracks have a name and no language: the choice is that name. "Off" stands
     * against any track turned on without the viewer; a chosen track is put on once an open ([done]).
     */
    fun liveSubtitleAction(tracks: List<TrackOption>, choice: String?, done: Boolean): SubtitleAction {
        if (choice.isNullOrBlank()) return SubtitleAction.None
        if (choice == PlaybackPrefsStore.SUBTITLES_OFF) {
            return if (tracks.any { it.selected }) SubtitleAction.Off else SubtitleAction.None
        }
        val track = tracks.firstOrNull { it.label.equals(choice, ignoreCase = true) }
        return if (done || track == null || track.selected) SubtitleAction.None else SubtitleAction.Select(track)
    }
}
