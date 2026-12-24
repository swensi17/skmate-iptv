package tv.own.owntv.core.uispec

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A home page drawn for an older version is not lost because a section got another name. */
class UiSpecStoredTest {

    /** The schema's own example of a home page, its button leading to [section]. */
    private fun home(section: String): String = """{"screens":{"home":${SduiCatalog.screens.getValue("home").example}}}"""
        .replace("\"LIVE_TV\"", "\"$section\"")

    @Test
    fun `a stored page that opens Downloads opens the recordings`() {
        val now = UiSpecs.parseStored(home("DOWNLOADS"))
        assertEquals(UiSpecs.parseStored(home("RECORDINGS")).screens.keys, now.screens.keys)
        assertTrue("the page was dropped", now.screens.containsKey("home"))
        assertTrue(now.screens.getValue("home").toString().contains("RECORDINGS"))
    }

    @Test
    fun `a new page cannot ask for a section that is not there`() {
        assertTrue(UiSpecs.parse(JSONObject(home("DOWNLOADS")), lightTheme = false) is UiParse.Refused)
        assertTrue(UiSpecs.parse(JSONObject(home("RECORDINGS")), lightTheme = false) is UiParse.Ok)
    }
}
