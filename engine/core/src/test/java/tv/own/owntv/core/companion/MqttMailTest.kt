package tv.own.owntv.core.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The way through a broker: what goes over the line, and that only the key of the QR opens it. No broker is asked. */
class MqttMailTest {
    private val example = lanExamples().getJSONObject("mail")
    private val box = MqttMail.Box(MailWay("m1", "mq.example:8084/mqtt"), example.getString("key"))

    @Test
    fun `the topic and the playlist agree with the examples`() {
        assertEquals(example.getString("topic"), box.topic)
        assertEquals("http://tv.example/list.m3u?a=1&b=2", MqttMail.payload(box, example.get("message").toString())?.server)
        assertNull(MqttMail.payload(MqttMail.Box(box.way), example.get("message").toString()))
        assertNull(MqttMail.payload(box, "hello"))
    }

    @Test
    fun `the key is only after the hash`() {
        assertEquals("s=m1", box.pageUrl.substringAfter('?').substringBefore('#'))
        assertEquals("m=${example.getString("key")}", box.pageUrl.substringAfter('#'))
        assertTrue(!box.topic.contains(example.getString("key")))
    }

    @Test
    fun `packets are those of the standard`() {
        assertArrayEquals(byteArrayOf(0x10, 13, 0, 4) + "MQTT".toByteArray() + byteArrayOf(4, 2, 0, 60, 0, 1) + "a".toByteArray(), MqttPacket.connect("a", 60))
        assertArrayEquals(byteArrayOf(0x82.toByte(), 8, 0, 1, 0, 3) + "a/b".toByteArray() + byteArrayOf(0), MqttPacket.subscribe("a/b"))
        val long = MqttPacket.publish("t", "x".repeat(200))
        assertArrayEquals(byteArrayOf(0x30, 0xCB.toByte(), 1, 0, 1, 't'.code.toByte()), long.copyOf(6))
    }

    @Test
    fun `packets are read whole however they were cut`() {
        val stream = byteArrayOf(0x20, 2, 0, 0) + byteArrayOf(0x90.toByte(), 3, 0, 1, 0) + MqttPacket.publish("t", "я".repeat(300))
        for (size in listOf(1, 3, 7, stream.size)) {
            val reader = MqttReader()
            val all = stream.toList().chunked(size).flatMap { reader.take(it.toByteArray())!! }
            assertEquals(listOf(MqttPacket.CONNACK, MqttPacket.SUBACK, MqttPacket.PUBLISH), all.map { it.type })
            assertTrue(all[0].accepted && all[1].subscribed)
            assertEquals("я".repeat(300), all[2].message())
        }
        assertNull("too long", MqttReader().take(byteArrayOf(0x30, -1, -1, -1, 0x7f)))
        assertNull("no length", MqttReader().take(ByteArray(8) { -1 }))
    }

    /** [RelayWays.parse] is as it was in 2.9.23: an old version, given the new list, sees the addresses it knew. */
    @Test
    fun `an old version passes by a broker in the list`() {
        val list = """[{"id":"m1","mqtt":"mq.example:8084/mqtt"},{"id":"1","base":"nutrokstore.xyz/skmate/tv/pair"}]"""
        assertEquals(listOf(RelayWay.FIRST), RelayWays.parse(list))
        assertEquals(listOf(MailWay("m1", "mq.example:8084/mqtt")), RelayWays.parseBrokers(list))
        assertTrue(RelayWays.parseBrokers("""[{"id":"1","base":"a.b/c"},{"id":"m2","mqtt":"wss://a.b"},{"id":"","mqtt":"a.b"}]""").isEmpty())
    }
}
