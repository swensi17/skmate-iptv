@file:Suppress("MaxLineLength")

package tv.own.owntv.ui.components

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A site's player is told and heard in its own words, one nobody knows is only shown. */
class SiteTalkTest {
    private val rutube = "https://rutube.ru/play/embed/7d0499b8e270c492ecf91060146edfa1"
    private val vimeo = "https://player.vimeo.com/video/76979871"

    private fun heard(address: String, text: String): List<Any?> =
        SiteTalk.of(address)!!.hear(JSONObject(text)).let { listOf(it.at, it.length, it.state) }

    @Test
    fun `rutube`() {
        val seek = JSONObject(SiteTalk.of(rutube)!!.seek(60f))
        assertEquals("player:setCurrentTime", seek.getString("type"))
        assertEquals(60.0, seek.getJSONObject("data").getDouble("time"), 0.0)
        assertEquals(listOf(5f, 90f, null), heard(rutube, """{"type":"player:currentTime","data":{"time":5,"duration":90}}"""))
        assertEquals(listOf(null, null, SiteHeard.State.PLAY), heard(rutube, """{"type":"player:changeState","data":{"state":"playing"}}"""))
        assertEquals(SiteHeard.State.AD, heard(rutube, """{"type":"player:adStart","data":{}}""").last())
        assertEquals(SiteHeard.State.ON, heard(rutube, """{"type":"player:adEnd"}""").last())
        assertEquals(SiteHeard.State.AD, heard(rutube, """{"type":"player:rollState","data":{"state":"play"}}""").last())
        assertEquals(SiteHeard.State.END, heard(rutube, """{"type":"player:playComplete"}""").last())
        assertEquals(listOf(null, null, null), heard(rutube, """{"type":"player:unheardOf"}"""))
        assertEquals(rutube, SiteTalk.opened(rutube))
    }

    @Test
    fun `vimeo`() {
        val progress = """{"event":"playProgress","data":{"seconds":2,"duration":9}}"""
        assertEquals(listOf(2f, 9f, SiteHeard.State.PLAY), heard(vimeo, progress))
        assertEquals(SiteHeard.State.END, heard(vimeo, """{"event":"finish"}""").last())
        assertEquals("$vimeo?autoplay=1&controls=0&playsinline=1", SiteTalk.opened(vimeo))
        SiteTalk.of(vimeo)!!.run { hello + begun + play + pause + loud + seek(3f) }.forEach { JSONObject(it) }
    }

    @Test
    fun `how far a site has come`() {
        fun step(address: String, text: String) = SiteTalk.of(address)!!.hear(JSONObject(text)).step
        val steps = listOf("init", "ready", "playOptionsLoaded", "qualityList").map { step(rutube, """{"type":"player:$it"}""")!! }
        assertEquals(steps.sorted(), steps)
        fun loaded(seconds: Int) = step(rutube, """{"type":"player:buffering","data":{"range":[{"start":0,"end":$seconds}]}}""")!!
        assertTrue(steps.last() < loaded(1) && loaded(1) < loaded(8) && loaded(8) == loaded(60) && loaded(60) < 1f)
        assertEquals(SiteHeard.MORE, step(rutube, """{"type":"player:adError"}"""))
        assertNull(step(rutube, """{"type":"player:currentTime","data":{"time":5}}"""))
        assertEquals(0.5f, step(vimeo, """{"event":"ready"}"""))
    }

    @Test
    fun `the sound of a site`() {
        assertEquals(0.5, JSONObject(SiteTalk.of(rutube)!!.volume(0.5f)).getJSONObject("data").getDouble("volume"), 0.0)
        assertEquals(0.5, JSONObject(SiteTalk.of(vimeo)!!.volume(0.5f)).getDouble("value"), 0.0)
    }

    @Test
    fun `any other site`() {
        assertNull(SiteTalk.of("https://ok.ru/videoembed/1"))
        assertEquals("https://ok.ru/videoembed/1?autoplay=1", SiteTalk.opened("https://ok.ru/videoembed/1"))
        assertEquals("https://vk.com/video_ext.php?id=1&autoplay=1", SiteTalk.opened("https://vk.com/video_ext.php?id=1"))
        assertTrue(TrailerReel(listOf("https://ok.ru/videoembed/1")).isPlain)
        assertFalse(TrailerReel(listOf(rutube)).isPlain)
        assertFalse("a key of YouTube", TrailerReel(listOf("abcdefghijk")).isPlain)
    }
}
