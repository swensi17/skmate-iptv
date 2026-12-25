package tv.own.owntv.ui.stage

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** A tinted card of a scrolling page stands at rest whole, as its rows do: "Backup" kept the foot of its first card. */
class WholeCardTest {
    @Test
    fun `every tinted card of a scrolling page is a whole part`() {
        val pages = File("src/main/java/tv/own/owntv").walk()
            .filter { it.extension == "kt" && ".listScroll(" in it.readText() }
            .toList()
        val cut = pages.flatMap { page ->
            val lines = page.readLines()
            lines.indices
                .filter { CARD.containsMatchIn(lines[it]) }
                .filter { at -> lines.subList(maxOf(0, at - CHAIN), at).none { line -> WHOLE.any { it in line } } }
                .map { "${page.name}:${it + 1}" }
        }
        assertEquals(emptyList<String>(), cut)
    }

    private companion object {
        val CARD = Regex("""^\s+\.background\(\S*Ink\.copy""")

        /** Marked as whole, or a hairline between rows, which has nothing to cut. */
        val WHOLE = listOf("wholePart()", ".height(1.mpx)")
        const val CHAIN = 5
    }
}
