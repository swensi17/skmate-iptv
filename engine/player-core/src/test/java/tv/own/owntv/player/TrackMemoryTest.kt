package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.player.PlaybackPrefsStore

class TrackMemoryTest {

    private fun t(id: Int, lang: String?, selected: Boolean = false, image: Boolean = false) =
        TrackOption(label = "", mpvId = id, selected = selected, image = image, lang = lang)

    @Test fun audioSwitchesToTheRememberedLanguage() {
        val tracks = listOf(t(1, "eng", selected = true), t(2, "deu"))
        assertEquals(2, TrackMemory.audioToSelect(tracks, null, "de")?.mpvId) // ISO-639-1 vs -2
    }

    @Test fun bibliographicCodesMatchTheirModernForm() {
        assertEquals(true, subtitleLanguageMatches("de", "ger"))
        assertEquals(true, subtitleLanguageMatches("fre", "fr-FR"))
        assertEquals(true, subtitleLanguageMatches("chi", "zho"))
        assertEquals(false, subtitleLanguageMatches("ger", "fre"))
    }

    @Test fun audioLeftAloneWhenAlreadyRightMissingOrNothingRemembered() {
        val tracks = listOf(t(1, "eng", selected = true), t(2, "ger"))
        assertNull(TrackMemory.audioToSelect(tracks, null, "en"))
        assertNull(TrackMemory.audioToSelect(tracks, null, "fra"))
        assertNull(TrackMemory.audioToSelect(tracks, null, ""))
    }

    @Test fun withNothingPickedTheLanguageOfTheSettingsThenOfTheApp() {
        val ru = java.util.Locale.forLanguageTag("ru-RU")
        assertEquals("deu", audioPreference("deu", ru))
        assertEquals("rus", audioPreference("", ru))
        assertEquals("nor", audioPreference("", java.util.Locale.forLanguageTag("nb-NO")))
        // The title's own language is not the app's.
        assertEquals("", audioPreference(tv.own.owntv.core.player.TrackLanguages.ORIGINAL, ru))
        val film = listOf(t(1, "eng", selected = true), t(2, "rus"))
        assertEquals(2, TrackMemory.audioToSelect(film, null, audioPreference("", ru))?.mpvId)
    }

    @Test fun aTrackWithNoLanguageIsKnownByItsName() {
        val tracks = listOf(named(1, "Track 1 - [English]", selected = true), named(2, "Track 2 - [Russian]"))
        assertEquals(2, TrackMemory.audioToSelect(tracks, null, "rus")?.mpvId)
        assertEquals(2, TrackMemory.audioToSelect(listOf(named(1, "Original", selected = true), named(2, "Русская озвучка")), null, "rus")?.mpvId)
        assertNull(TrackMemory.audioToSelect(listOf(named(1, "Дубляж", selected = true), named(2, "Оригинал")), null, "rus"))
    }

    @Test fun aSoundTheBoxCannotPlayIsNeverChosenForTheViewer() {
        val tracks = listOf(t(1, "eng", selected = true), t(2, "rus").copy(playable = false), t(3, "rus"))
        assertEquals(3, TrackMemory.audioToSelect(tracks, null, "rus")?.mpvId)
        assertNull(TrackMemory.audioToSelect(tracks.take(2), null, "rus"))
    }

    private fun pick(tracks: List<TrackOption>, remembered: String?, wish: String = "rus") =
        TrackMemory.audioToSelect(tracks, remembered, wish)?.mpvId

    @Test fun theViewersPickComesBeforeTheLanguageOfTheSettings() {
        val opened = listOf(t(1, "eng"), t(2, "rus", selected = true))
        val again = listOf(t(7, "eng"), t(9, "ru-RU", selected = true))
        assertEquals(7, pick(again, TrackMemory.choiceOf(opened[0])))
        assertNull(pick(again, TrackMemory.choiceOf(opened[1])))
        // The picked language is gone from this programme: the viewer's own is next, then the stream's.
        val film = listOf(t(1, "eng", selected = true), t(2, "rus"))
        assertEquals(2, pick(film, "deu|Track 3"))
        assertNull(pick(film, "deu|Track 3", wish = "fra"))
    }

    @Test fun oneOfTwoTracksOfALanguageIsRemembered() {
        val tracks = listOf(
            named(1, "Дубляж", selected = true).copy(lang = "rus", typeIndex = 0), named(2, "Одноголосый").copy(lang = "rus", typeIndex = 1),
            t(3, "eng").copy(typeIndex = 2),
        )
        assertEquals(2, pick(tracks, TrackMemory.choiceOf(tracks[1])))
        val unnamed = listOf(t(1, null, selected = true).copy(typeIndex = 0), t(2, "und").copy(typeIndex = 1))
        assertEquals(2, pick(unnamed, TrackMemory.choiceOf(unnamed[1])))
    }

    @Test fun aPickKeptByAnOlderVersionOrAnotherEngineIsUnderstood() {
        val tracks = listOf(t(1, "rus", selected = true), t(2, "en"))
        assertEquals(2, pick(tracks, "eng"))
        assertEquals(2, pick(tracks, "Track 2 - [English]"))
        assertEquals(4, pick(listOf(named(3, "Track 1 - [Russian]", selected = true), named(4, "Track 2 - [English]")), "eng|English"))
        assertEquals("eng", TrackMemory.languageOf("eng|English"))
        assertEquals("eng", TrackMemory.languageOf("eng"))
        assertNull(TrackMemory.languageOf("Track 2 - [English]"))
    }

    @Test fun aCommentaryIsOnlyTheViewersOwnChoice() {
        val blind = named(2, "Тифлокомментарий").copy(lang = "rus")
        val tracks = listOf(t(1, "eng", selected = true), blind, t(3, "rus"))
        assertEquals(3, pick(tracks, null))
        assertNull(pick(tracks.take(2), null))
        assertEquals(2, pick(tracks, TrackMemory.choiceOf(blind)))
        assertNull(pick(listOf(t(1, "eng", selected = true), t(2, "rus").copy(commentary = true)), null))
        // The engine took it by the language alone.
        assertEquals(1, pick(listOf(t(1, "eng"), blind.copy(selected = true)), null))
        listOf("Audio Description", "Director's commentary", "Russian (AD)").forEach { assertEquals(it, true, named(1, it).isCommentary()) }
        listOf("Adidas TV", "Русский", "English 5.1").forEach { assertEquals(it, false, named(1, it).isCommentary()) }
    }

    @Test fun anAbsentLanguageLeavesTheStreamAlone() {
        assertNull(pick(listOf(t(1, "eng", selected = true), t(2, "deu")), null))
        assertNull(pick(listOf(t(1, "eng", selected = true), t(2, "rus")), null, wish = ""))
        listOf("ru", "rus", "ru-RU", "RUS").forEach { assertEquals(it, 2, pick(listOf(t(1, "eng", selected = true), t(2, it)), null)) }
        listOf("Русский", "Russian", "Russian 2").forEach {
            assertEquals(it, 2, pick(listOf(named(1, "English", selected = true), named(2, it)), null))
        }
    }

    @Test fun subtitlesOffOnlyActsWhenOneIsOn() {
        val on = listOf(t(1, "eng", selected = true))
        val off = listOf(t(1, "eng"))
        assertEquals(TrackMemory.SubtitleAction.Off, TrackMemory.subtitleAction(on, PlaybackPrefsStore.SUBTITLES_OFF, allowImage = false))
        assertEquals(TrackMemory.SubtitleAction.None, TrackMemory.subtitleAction(off, PlaybackPrefsStore.SUBTITLES_OFF, allowImage = false))
    }

    @Test fun bitmapSubtitleIsSkippedUnlessAllowed() {
        val tracks = listOf(t(1, "ger", image = true), t(2, "ger"))
        assertEquals(TrackMemory.SubtitleAction.Select(tracks[1]), TrackMemory.subtitleAction(tracks, "ger", allowImage = false))
        assertEquals(TrackMemory.SubtitleAction.Select(tracks[0]), TrackMemory.subtitleAction(tracks, "ger", allowImage = true))
        assertEquals(TrackMemory.SubtitleAction.None, TrackMemory.subtitleAction(listOf(tracks[0]), "ger", allowImage = false))
    }

    private fun named(id: Int, name: String, selected: Boolean = false) =
        TrackOption(label = name, mpvId = id, selected = selected)

    private fun live(tracks: List<TrackOption>, choice: String?, done: Boolean) =
        TrackMemory.liveSubtitleAction(tracks, choice, done)

    /** A stream turns its subtitles on by itself at every open and reconnect: "off" is applied each time. */
    @Test fun liveSubtitlesStayOffAcrossReopens() {
        val shown = listOf(named(3, "Track 1 - [English]", selected = true))
        val off = PlaybackPrefsStore.SUBTITLES_OFF
        assertEquals(TrackMemory.SubtitleAction.Off, live(shown, off, done = false))
        assertEquals(TrackMemory.SubtitleAction.Off, live(shown, off, done = true))
        assertEquals(TrackMemory.SubtitleAction.None, live(listOf(named(3, "Track 1")), off, done = false))
        assertEquals(TrackMemory.SubtitleAction.None, live(shown, null, done = false))
    }

    @Test fun liveSubtitlesComeBackByNameOnceAnOpen() {
        val tracks = listOf(named(3, "English"), named(4, "Deutsch"))
        assertEquals(TrackMemory.SubtitleAction.Select(tracks[1]), live(tracks, "deutsch", done = false))
        assertEquals(TrackMemory.SubtitleAction.None, live(tracks, "deutsch", done = true))
        assertEquals(TrackMemory.SubtitleAction.None, live(tracks, "Polski", done = false))
    }
}
