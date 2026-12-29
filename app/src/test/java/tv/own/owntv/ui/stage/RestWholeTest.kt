package tv.own.owntv.ui.stage

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestWholeTest {

    private fun rows(first: Float, height: Float, count: Int, gap: Float = 0f): List<Strip> =
        List(count) { Strip(first + it * (height + gap), first + it * (height + gap) + height) }

    @Test
    fun `a row cut by the bottom edge shows that the list goes on`() {
        assertEquals(Strip(0f, 350f), wholeWindow(350f, rows(0f, 100f, 4), sliver = 12f))
        val thin = wholeWindow(310f, rows(0f, 100f, 4), sliver = 12f)
        assertEquals("a thin strip of one says nothing", Strip(0f, 300f), thin)
    }

    @Test
    fun `rows that fill the window exactly all stay`() {
        assertEquals(Strip(0f, 400f), wholeWindow(400f, rows(0f, 100f, 4)))
        assertEquals("half a pixel of rounding is no cut", Strip(0f, 399.5f), wholeWindow(399.5f, rows(0f, 100f, 4)))
    }

    @Test
    fun `a row cut by the top edge is not drawn either`() {
        assertEquals(Strip(60f, 400f), wholeWindow(400f, rows(-40f, 100f, 5)))
    }

    @Test
    fun `the row with the cursor is drawn even when it sticks out`() {
        val all = rows(0f, 100f, 4)
        assertEquals(Strip(0f, 350f), wholeWindow(350f, all, kept = listOf(Strip(310f, 390f))))
    }

    @Test
    fun `a picture taller than the window is shown as far as it goes`() {
        assertEquals(Strip(0f, 350f), wholeWindow(350f, listOf(Strip(0f, 900f))))
    }

    @Test
    fun `cards of different heights are drawn to the edge`() {
        val cards = listOf(Strip(0f, 100f), Strip(250f, 400f), Strip(200f, 300f))
        assertEquals(Strip(0f, 350f), wholeWindow(350f, cards))
    }

    @Test
    fun `beside a picture a title cut by the top edge waits even when no other line is whole`() {
        val title = listOf(Strip(-20f, 30f))
        assertEquals(Strip(30f, 350f), wholeWindow(350f, title, alone = false))
        assertEquals("the only rows there are stay", Strip(0f, 350f), wholeWindow(350f, title))
    }

    @Test
    fun `a moving list keeps the edges it rested in`() {
        val rested = wholeWindow(790f, rows(-40f, 100f, 9))
        assertEquals(Strip(60f, 790f), rested)
        assertEquals("a held key brings no extra row in", rested, movingWindow(790f, rested))
    }

    @Test
    fun `a moving list of large cards is drawn whole`() {
        val rested = wholeWindow(900f, rows(-300f, 500f, 3))
        assertEquals(Strip(200f, 900f), rested)
        assertEquals(Strip(0f, 900f), movingWindow(900f, rested))
        assertEquals("nothing known yet", Strip(0f, 900f), movingWindow(900f, null))
    }

    /** Every vertical list goes through the same parts, so that they all begin and end alike. */
    @Test
    fun `no screen has a plain vertical list`() {
        val root = File("src/main/java/tv/own/owntv")
        assertTrue(root.isDirectory)
        val own = setOf(
            "ListParts.kt", "PhoneWelcomeScreen.kt", "SduiRenderer.kt", "TvBoxFit.kt",
            "WholeRows.kt", "MobileProfiles.kt", "MobilePosterGrid.kt",
            // One long text that turns its own pages, not a list.
            "WholeText.kt",
        )
        val plain = Regex("""\bLazyColumn\s*[({]|\bLazyVerticalGrid\s*\(|\bverticalScroll\s*\(""")
        val found = root.walk().filter { it.extension == "kt" && it.name !in own }.flatMap { file ->
            file.readLines().map(String::trim)
                .filter { !it.startsWith("//") && !it.startsWith("*") && plain.containsMatchIn(it) }
                .map { "${file.name}: $it" }
        }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
