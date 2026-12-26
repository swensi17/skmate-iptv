package tv.own.owntv.features.mobile

import androidx.compose.ui.graphics.vector.PathParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.readArt

class MobileArtTest {
    @Test
    fun `every drawing can be read`() {
        val drawings = readArt(File("src/main/res/raw/mobile_art.txt").readLines())
        assertEquals(MobileArt.entries.map { it.name }, drawings.keys.drop(1))
        drawings.forEach { (name, layers) ->
            assertTrue(name, layers.isNotEmpty())
            layers.forEach { assertTrue(name, PathParser().parsePathString(it.path).toNodes().size > 1) }
        }
    }
}
