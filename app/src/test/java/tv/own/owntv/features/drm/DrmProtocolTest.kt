package tv.own.owntv.features.drm

import android.view.KeyEvent
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity

class DrmProtocolTest {
    private fun channel(id: Long, catchup: Boolean = false, days: Int = 0) =
        ChannelEntity(
            id = id, sourceId = 1, name = "Канал $id", streamUrl = "http://x/$id",
            catchup = catchup, catchupDays = days,
        )

    @Test fun `a long list goes in parts that add up to all of it`() {
        val parts = DrmSay.channels((1L..1_201L).map { channel(it) }) { null }.map(::JSONObject)
        assertEquals(listOf(0, 500, 1_000), parts.map { it.getInt("from") })
        assertEquals(1_201, parts.sumOf { it.getJSONArray("list").length() })
        assertTrue(parts.all { it.getInt("total") == 1_201 })
        assertEquals("1201", parts.last().getJSONArray("list").getJSONArray(200).getString(0))
    }

    @Test fun `an empty playlist empties the list of the page too`() {
        val only = JSONObject(DrmSay.channels(emptyList()) { null }.single())
        assertEquals(0, only.getInt("from"))
        assertEquals(0, only.getJSONArray("list").length())
    }

    @Test fun `days of archive`() {
        assertEquals(0, channel(1, catchup = false, days = 5).archiveDays)
        assertEquals(5, channel(1, catchup = true, days = 5).archiveDays)
        assertTrue(channel(1, catchup = true, days = 0).archiveDays > 0)
    }

    @Test fun `every channel is null, a category its places`() {
        val rail = listOf(DrmCategory("~all", "Все", null), DrmCategory("FOLDER:3", "Кино", listOf(2, 0)))
        val text = DrmSay.lists(rail, listOf(DrmPlaylist(7, "Мой", true)), false)
        val cats = JSONObject(text).getJSONArray("categories")
        assertTrue(cats.getJSONObject(0).isNull("items"))
        assertEquals("[2,0]", cats.getJSONObject(1).getJSONArray("items").toString())
    }

    @Test fun `a recording crosses with its programme`() {
        val play = DrmPlay("playing", 5, "~all", archive = DrmProgramme(1_000, 2_000, "Кино", true), size = "1920x1080")
        val o = JSONObject(DrmSay.play(play, 1_500, 9_000))
        assertEquals("[1000,2000,\"Кино\",1]", o.getJSONObject("play").getJSONArray("archive").toString())
        assertEquals(1_500L, o.getLong("moment"))
        val idle = JSONObject(DrmSay.play(DrmPlay("idle", null, "~all"), 1, 1)).getJSONObject("play")
        assertTrue(idle.isNull("id") && idle.isNull("archive"))
    }

    @Test fun `the page's requests are read`() {
        assertEquals(DrmAsk.Open(12, "FOLDER:3"), DrmAsk.of("""{"t":"open","id":"12","category":"FOLDER:3"}"""))
        assertEquals(
            DrmAsk.OpenAt(12, 1_700_000_000_000, true),
            DrmAsk.of("""{"t":"openAt","id":"12","at":1700000000000,"exact":true}"""),
        )
        assertEquals(DrmAsk.PickTrack(false, null), DrmAsk.of("""{"t":"pickTrack","kind":"subs","id":null}"""))
        assertEquals(DrmAsk.Picture(null), DrmAsk.of("""{"t":"picture","box":null,"width":960,"height":540}"""))
        assertEquals(
            DrmAsk.Picture(DrmBox(0.5f, 0.1f, 0.25f, 0.25f)),
            DrmAsk.of("""{"t":"picture","box":{"x":480,"y":54,"w":240,"h":135},"width":960,"height":540}"""),
        )
    }

    @Test fun `an order made on the page is read`() {
        assertEquals(
            DrmAsk.Move("FOLDER:3", 12, 9),
            DrmAsk.of("""{"t":"move","key":"FOLDER:3","id":"12","before":"9"}"""),
        )
        assertEquals(DrmAsk.Move("~fav", 12, null), DrmAsk.of("""{"t":"move","key":"~fav","id":"12","before":null}"""))
        assertEquals(
            DrmAsk.MoveCategory("FOLDER:3", "FOLDER:1"),
            DrmAsk.of("""{"t":"moveCategory","key":"FOLDER:3","before":"FOLDER:1"}"""),
        )
        assertEquals(
            DrmAsk.Grid(4, listOf(1, 2), 1_000, 2_000),
            DrmAsk.of("""{"t":"grid","n":4,"ids":["1","2"],"from":1000,"to":2000}"""),
        )
        assertEquals(DrmAsk.Search, DrmAsk.of("""{"t":"search"}"""))
    }

    @Test fun `an item stands right before the other one, or last`() {
        fun moved(from: Int, before: String?): String {
            val list = mutableListOf("a", "b", "c", "d")
            val to = placeFor(list.toList(), from, before)
            list.add(to, list.removeAt(from))
            return list.joinToString("")
        }
        assertEquals("bacd", moved(0, "c"))
        assertEquals("dabc", moved(3, "a"))
        assertEquals("bcda", moved(0, null))
    }

    @Test fun `anything else is not a request`() {
        listOf(
            "", "null", "[]", "{}", """{"t":"eval","code":"1"}""", """{"t":"open"}""",
            """{"t":"open","id":"x","category":"a"}""",
        ).forEach {
            assertNull(it, DrmAsk.of(it))
        }
        assertNull(DrmAsk.of("""{"t":"prefs","text":"${"a".repeat(30_000)}"}"""))
        val many = (1..500).joinToString(",") { "\"$it\"" }
        assertTrue((DrmAsk.of("""{"t":"want","ids":[$many]}""") as DrmAsk.Want).channels.size < 100)
    }

    @Test fun `the remote's keys, and the ones left to the system`() {
        assertEquals("ok", drmKeyOf(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals("back", drmKeyOf(KeyEvent.KEYCODE_BACK))
        assertEquals("red", drmKeyOf(KeyEvent.KEYCODE_PROG_RED))
        assertEquals("7", drmKeyOf(KeyEvent.KEYCODE_7))
        assertEquals("0", drmKeyOf(KeyEvent.KEYCODE_NUMPAD_0))
        listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_A)
            .forEach { assertNull(drmKeyOf(it)) }
    }

    @Test fun `the page hears the app's text size`() {
        val said = DrmRemote.suspend(false, 1.5f, 1.2f)
        assertTrue(said, said.contains("\"text\":1.5") && said.contains("\"on\":false"))
    }

    @Test fun `a moved category stands in its new place at once`() {
        fun row(key: String) = DrmCategory(key, key, null)
        val rail = listOf("all", "fav", "a", "b", "hidden", "c").map(::row)
        assertEquals(listOf("all", "fav", "c", "a", "hidden", "b"), rail.inOrder(listOf("c", "a", "b")).map { it.key })
        assertEquals("a group the page has not seen changes nothing", rail, rail.inOrder(listOf("new", "a", "b", "c")))
        assertEquals(rail, rail.inOrder(emptyList()))
    }

    @Test fun `a recording without a guide stands in its hour`() {
        val p = drmHourOf(3_600_000L * 5 + 1_234)
        assertEquals(3_600_000L * 5, p.start)
        assertEquals(3_600_000L * 6, p.stop)
    }

    /** The page is built for the oldest WebView the app runs on and asks nothing of the network but pictures. */
    @Test fun `the built page`() {
        val page = File("src/main/assets/drm/index.html").readText()
        assertTrue(page.contains("default-src 'none'"))
        assertFalse(page.contains("connect-src"))
        val code = File("src/main/assets/drm/drm.js").readText()
        listOf("=>", "`", "fetch(", "XMLHttpRequest", "eval(")
            .forEach { assertFalse("drm.js has $it", code.contains(it)) }
    }

    /** Held Back opens the settings of the Lite version; only a hold of several seconds closes the app there. */
    @Test fun `held Back belongs to the Lite version`() {
        val closes = tv.own.owntv.MainActivity.Companion::heldBackCloses
        assertFalse(closes(1, true, true))
        assertFalse(closes(25, false, true))
        assertTrue(closes(60, false, true))
        assertTrue(closes(1, true, false))
        assertTrue(closes(12, false, false))
        assertFalse(closes(11, false, false))
    }
}
