@file:Suppress("MaxLineLength")

package tv.own.owntv.core.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What is said on the page of a clip, and the clips that stand under it. */
class ClipFactsTest {
    private fun clips(ids: IntRange) =
        KinoReader.clipsOf(ids.joinToString(",", """{"v":[""", "]}") { """["k$it","Ролик $it",60,"2026-12"]""" })

    private fun film(id: String, by: String) =
        KinoReader.hallOf("""{"films":[{"id":"$id","n":"Фильм","p":"/a.jpg","u":["https://a/1.mp4"],"w":"$by"}]}""").films.single()

    @Test
    fun `an answer is read whole, and one with little in it as it is`() {
        val all = ClipFacts.of("""{"d":" Текст ","a":"2026-12-29","v":1200000,"by":"Канал","c":"a","s":3180}""")
        assertEquals("Текст", all.plot)
        assertEquals(1_200_000L, all.views)
        assertEquals(listOf("2026-12-29", "Канал", "a"), listOf(all.cameOut, all.by, all.channel))
        val little = ClipFacts.of("""{"d":null,"s":60}""")
        assertEquals("", little.plot + little.cameOut + little.by + little.channel)
        assertEquals(0L, little.views)
        assertEquals(60, little.seconds)
    }

    @Test
    fun `the site tells of clips and of what the author added from it`() {
        assertEquals("tube-k1", clips(1..1).single().siteKey)
        assertEquals("x0123456789", film("x0123456789", "mine").siteKey)
        assertNull("TMDB tells of it", film("m19", "mine").siteKey)
        assertNull(film("x0123456789", "arc").siteKey)
    }

    @Test
    fun `older clips come first, then the newer ones, twenty at most`() {
        val all = clips(1..30)
        assertEquals(listOf("tube-k4", "tube-k5", "tube-k1", "tube-k2"), clipsAround(clips(1..5), "tube-k3").map { it.key })
        assertEquals((6..25).map { "tube-k$it" }, clipsAround(all, "tube-k5").map { it.key })
        assertEquals("not of the channel's clips here", all.take(20), clipsAround(all, "tube-other"))
    }

    @Test
    fun `a channel is found by its number or by the clip in it`() {
        val tubes = listOf(KinoTube("a", "А", 5, clips(1..5)), KinoTube("b", "Б", 5, clips(6..10)))
        val none = emptyMap<String, KinoTubePages.Had>()
        assertEquals("b", none.tubeOf(tubes, clips(7..7).single(), "")?.id)
        assertEquals("a", none.tubeOf(tubes, clips(99..99).single(), "a")?.id)
        assertNull(none.tubeOf(tubes, clips(99..99).single(), ""))
    }
}
