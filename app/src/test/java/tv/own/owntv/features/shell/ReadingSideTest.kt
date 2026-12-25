package tv.own.owntv.features.shell

import androidx.compose.ui.unit.LayoutDirection
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingSideTest {

    @Test
    fun `a screen read from the right moves the other way`() {
        assertEquals(1f, LayoutDirection.Ltr.sign())
        assertEquals(-1f, LayoutDirection.Rtl.sign())
    }

    /** In Arabic the open menu and the categories covered the list, because the screen was pushed towards them. */
    @Test
    fun `nothing is pushed by the menus without regard to the reading side`() {
        val plain = Regex("""translationX = (menuPush|listPush)""")
        val found = File("src/main/java/tv/own/owntv").walk().filter { it.extension == "kt" }
            .filter { plain.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
