package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SurroundLabelTest {

    @Test
    fun sixChannelsAreFiveAndASubwoofer() {
        assertEquals("5.1", surroundLabel(6))
        assertEquals("7.1", surroundLabel(8))
        assertEquals("4.0", surroundLabel(4))
    }
}
