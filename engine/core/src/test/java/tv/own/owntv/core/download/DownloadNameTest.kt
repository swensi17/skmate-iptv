package tv.own.owntv.core.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadNameTest {

    @Test
    fun theSecondOfOneNameIsNumberedBeforeItsExtension() {
        assertEquals("Dune.mp4", numberedName("Dune.mp4", 1))
        assertEquals("Dune (2).mp4", numberedName("Dune.mp4", 2))
        assertEquals("Mr. Robot (3).mkv", numberedName("Mr. Robot.mkv", 3))
        assertEquals("Dune (2)", numberedName("Dune", 2))
    }
}
