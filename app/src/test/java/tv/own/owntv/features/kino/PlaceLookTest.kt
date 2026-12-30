package tv.own.owntv.features.kino

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceLookTest {
    private val look = PlaceLook(100.dp, 0.dp, 0.dp, 0.dp, rooms = listOf(1.dp, 2.dp, 3.dp))

    @Test
    fun `the first and the tenth take their own room`() {
        assertEquals(1.dp, look.room(1))
        assertEquals(3.dp, look.room(10))
        (2..9).forEach { assertEquals(2.dp, look.room(it)) }
    }
}
