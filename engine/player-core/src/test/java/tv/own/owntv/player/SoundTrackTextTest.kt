package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Two 5.1 tracks of one language, or of none: the list must show two different rows, and a choice must be kept. */
class SoundTrackTextTest {

    @Test
    fun `equal names are told apart, and a track with none goes by its number`() {
        assertEquals(listOf("русский", "русский 2", "English"), SoundTrackText.distinct(listOf("русский", "русский", "English")))
        assertEquals(listOf("1", "2"), SoundTrackText.distinct(listOf(null, " ")))
    }

    @Test
    fun `the second of two equal tracks is found again by its name`() {
        val names = SoundTrackText.distinct(listOf("русский", "русский"))
        assertEquals(1, names.indexOf(names[1]))
    }

    @Test
    fun `a track shows its language and its own name`() {
        val ru = java.util.Locale.forLanguageTag("ru")
        fun shown(label: String, lang: String?) = SoundTrackText.shown(label, lang, ru)
        assertEquals("Русский", shown("", "rus"))
        assertEquals("Русский · Дубляж", shown("Дубляж", "ru"))
        assertEquals("Русский · MVO (LostFilm)", shown("MVO (LostFilm)", "rus"))
        assertEquals("Дубляж", shown("Дубляж", null))
        assertEquals("Немецкий", shown("", "ger"))
        assertNull(shown("", "und"))
        // The language is not said twice.
        assertEquals("Русская озвучка", shown("Русская озвучка", "rus"))
        assertEquals("Русский", shown("Russian", "rus"))
        assertEquals("Русский 2", shown("русский 2", "rus"))
    }

    @Test
    fun `libvlc's own words give way to the language`() {
        val ru = java.util.Locale.forLanguageTag("ru")
        assertEquals("Русский", SoundTrackText.shown("Track 2 - [Russian]", "rus", ru))
        assertEquals("Русский · Дубляж", SoundTrackText.shown("Дубляж - [Russian]", "rus", ru))
        assertEquals("Track 2 - [Russian]", SoundTrackText.shown("Track 2 - [Russian]", null, ru))
        assertNull(SoundTrackText.shown("Track 2", null, ru))
    }

    @Test
    fun `the line under a name says the channels and the sound's own name`() {
        assertEquals("5.1 · Dolby Digital", SoundTrackText.detail("audio/ac3", 6))
        assertEquals("5.1 · Dolby Digital", SoundTrackText.detail("A52 Audio (aka AC3)", 6))
        assertEquals("STEREO · AAC", SoundTrackText.detail("audio/mp4a-latm", 2))
        assertEquals("STEREO · MPEG", SoundTrackText.detail("mpga", 2))
        assertEquals("7.1 · Dolby Atmos", SoundTrackText.detail("audio/eac3-joc", 8))
        assertEquals("DTS", SoundTrackText.detail("dts", -1))
        assertNull(SoundTrackText.detail(null, null))
        assertNull(SoundTrackText.detail("something new", 0))
    }
}
