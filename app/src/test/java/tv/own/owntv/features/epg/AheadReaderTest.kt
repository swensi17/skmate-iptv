package tv.own.owntv.features.epg

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A held key passes rows faster than they are read: each used to be read to its end, seen or not. */
class AheadReaderTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val asked = mutableListOf<Int>()
    private val answers = HashMap<Int, CompletableDeferred<Boolean>>()
    private val known = HashSet<Int>()
    private var read = 0

    private val reader = AheadReader<Int>(
        scope,
        isKnown = { it in known },
        read = { key ->
            asked += key
            CompletableDeferred<Boolean>().also { answers[key] = it }.await().also { if (it) known += key }
        },
        onRead = { read++ },
    )

    private fun answer(key: Int, found: Boolean = true) = answers.getValue(key).complete(found)

    @After
    fun close() = scope.cancel()

    @Test
    fun `the nearest come first and no more at once than told`() {
        reader.want(listOf(1, 2, 3), atOnce = 2)
        assertEquals(listOf(1, 2), asked)
        answer(1)
        assertEquals(listOf(1, 2, 3), asked)
        assertEquals(1, read)
    }

    @Test
    fun `what the list has left is dropped and makes room for what it has come to`() {
        reader.want(listOf(1, 2, 3), atOnce = 1)
        reader.want(listOf(7, 8), atOnce = 1)
        assertEquals(listOf(1, 7), asked)
        answer(1)
        assertEquals("nobody waits for the first any more", 0, read)
        answer(7)
        assertEquals(listOf(1, 7, 8), asked)
    }

    @Test
    fun `what is known or on its way is not asked for again`() {
        known += 1
        reader.want(listOf(1, 2), atOnce = 4)
        reader.want(listOf(2, 1), atOnce = 4)
        assertEquals(listOf(2), asked)
    }

    @Test
    fun `an empty answer is told and does not hold up the others`() {
        reader.want(listOf(1, 2), atOnce = 1)
        answer(1, found = false)
        assertTrue(reader.isEmpty(1))
        assertEquals(listOf(1, 2), asked)
        reader.forget()
        assertEquals(false, reader.isEmpty(1))
    }
}
