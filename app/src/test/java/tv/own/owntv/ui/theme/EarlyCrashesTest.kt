package tv.own.owntv.ui.theme

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EarlyCrashesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `one crash at the start changes nothing, the second in a row does, once`() {
        val count = File(folder.root, "count")
        assertFalse(EarlyCrashes.takeRepeated(count))
        EarlyCrashes.add(count)
        assertFalse(EarlyCrashes.takeRepeated(count))
        EarlyCrashes.add(count)
        assertTrue(EarlyCrashes.takeRepeated(count))
        assertFalse(EarlyCrashes.takeRepeated(count))
    }

    @Test
    fun `a spoilt count is no count`() {
        val count = File(folder.root, "count").apply { writeText("?") }
        assertFalse(EarlyCrashes.takeRepeated(count))
        EarlyCrashes.add(count)
        assertFalse(EarlyCrashes.takeRepeated(count))
    }
}
