package tv.own.owntv.core.companion

import android.content.SharedPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.model.SourceType
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneRelayTest {

    @Test
    fun anM3uFromThePhoneIsAPlaylistByAddress() {
        val p = PhoneRelay.toPayload(JSONObject("""{"kind":"m3u","url":"http://h/list.m3u","name":"Дом"}"""))!!
        assertEquals(SourceType.M3U, p.type)
        assertEquals("http://h/list.m3u", p.server)
        assertEquals("Дом", p.name)
    }

    @Test
    fun anXtreamAccountKeepsServerUserAndPassword() {
        val p = PhoneRelay.toPayload(JSONObject("""{"kind":"xtream","server":"http://h:8080","user":"u","password":"p","name":"X"}"""))!!
        assertEquals(SourceType.XTREAM, p.type)
        assertEquals("http://h:8080", p.server)
        assertEquals("u", p.user)
        assertEquals("p", p.pass)
    }

    @Test
    fun anythingElseIsNotAPlaylist() {
        assertNull(PhoneRelay.toPayload(JSONObject("""{"kind":"backup","data":"…"}""")))
        assertNull(PhoneRelay.toPayload(JSONObject("""{"kind":"m3u","url":""}""")))
    }

    @Test
    fun theQrLeadsToTheSitesPageWithTheCode() {
        assertEquals("https://skmate.uz/add/?c=123456", PhoneRelay.Code("123456", "s", 0L).pageUrl)
        val url = PhoneRelay.Code("123456", "s", 0L, ByteArray(32) { it.toByte() }).pageUrl
        assertEquals(43, url.substringAfter("#k=").length)
    }

    private val key = ByteArray(32) { (it * 7).toByte() }

    /** Sealed as the phone page seals it: AES-256-GCM, 12-byte nonce, "skmate-pair-v1:" + code as AAD. */
    private fun seal(code: String, json: String, k: ByteArray = key): JSONObject {
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(k, "AES"), javax.crypto.spec.GCMParameterSpec(128, nonce))
        c.updateAAD("skmate-pair-v1:$code".toByteArray())
        val box = c.doFinal(json.toByteArray())
        return JSONObject().put("kind", "enc").put("n", PhoneRelay.b64(nonce)).put("b", PhoneRelay.b64(box))
    }

    private val playlist = """{"kind":"m3u","url":"http://h.tv/list.m3u","name":"Дом"}"""

    @Test
    fun aSealedPlaylistOpensWithItsKeyAndCode() {
        val p = PhoneRelay.received(PhoneRelay.Code("111111", "s", 0L, key), seal("111111", playlist))!!
        assertEquals("http://h.tv/list.m3u", p.server)
        assertEquals("Дом", p.name)
    }

    @Test
    fun aPlaylistFromAComputerOpensWithTheTypedKey() {
        val short = PhoneRelay.typedKey("ABCD2345", "123456")
        assertEquals("WV_76QQZqP96HaqbUovNJCPtdqoy8uNRbfutwtg3RYU", PhoneRelay.b64(short)) // the same value the web app and the page make
        val sent = seal("123456", playlist, short)
        assertEquals("http://h.tv/list.m3u", PhoneRelay.received(PhoneRelay.Code("123456", "s", 0L, key, "ABCD2345"), sent)?.server)
        assertNull(PhoneRelay.received(PhoneRelay.Code("123456", "s", 0L, key, "ABCD2346"), sent))
    }

    @Test
    fun aCodeWithAKeyTakesNothingElse() {
        val code = PhoneRelay.Code("111111", "s", 0L, key)
        assertNull(PhoneRelay.received(code, JSONObject(playlist))) // open
        assertNull(PhoneRelay.received(code, seal("222222", playlist))) // another code
        assertNull(PhoneRelay.received(code, seal("111111", playlist, ByteArray(32)))) // another key
        val changed = seal("111111", playlist)
        val b = changed.getString("b")
        changed.put("b", (if (b[3] == 'A') "B" else "A").let { b.substring(0, 3) + it + b.substring(4) })
        assertNull(PhoneRelay.received(code, changed)) // a byte changed
        assertNull(PhoneRelay.received(code, seal("111111", """{"kind":"m3u","url":"hello"}"""))) // not a playlist
    }

    /** The large kind of the service: its text is the sealed box itself. */
    private fun file(code: String, json: String): JSONObject {
        val box = seal(code, json)
        val text = JSONObject().put("sealed", 1).put("n", box.getString("n")).put("b", box.getString("b"))
        return JSONObject().put("kind", "backup").put("text", text.toString())
    }

    private val list = "#EXTM3U\n#EXTINF:-1,Первый\nhttp://h.tv/1\n"
    private val code = PhoneRelay.Code("111111", "s", 0L, key)

    private fun deflated(text: String): String {
        val out = java.io.ByteArrayOutputStream()
        val raw = java.util.zip.Deflater(9, true)
        java.util.zip.DeflaterOutputStream(out, raw).use { it.write(text.toByteArray()) }
        return PhoneRelay.b64(out.toByteArray())
    }

    @Test
    fun aShortFileComesAsText() {
        val json = JSONObject().put("kind", "file").put("file", "дом.m3u8").put("name", "").put("text", "\uFEFF\n$list")
        val got = PhoneRelay.receivedFile(code, file("111111", json.toString())) as PhoneFile.Playlist
        assertEquals("дом.m3u8", got.file)
        assertEquals("", got.name)
        assertEquals("\uFEFF\n$list", String(got.bytes))
    }

    @Test
    fun aLongFileComesDeflated() {
        val long = "#EXTM3U\n" + (1..20_000).joinToString("") { "#EXTINF:-1,Канал $it\nhttp://h.tv/$it\n" }
        val json = JSONObject().put("kind", "file").put("file", "tv.m3u").put("name", "Дача").put("gz", deflated(long))
        val got = PhoneRelay.receivedFile(code, file("111111", json.toString())) as PhoneFile.Playlist
        assertEquals("Дача", got.name)
        assertEquals(long, String(got.bytes))
    }

    @Test
    fun aFileThatIsNoListIsRefusedInWords() {
        fun of(json: JSONObject) = PhoneRelay.receivedFile(code, file("111111", json.put("kind", "file").toString()))
        assertEquals(PhoneFile.NotPlaylist, of(JSONObject().put("text", "<html>hello</html>")))
        assertEquals(PhoneFile.NotPlaylist, of(JSONObject()))
        assertEquals(PhoneFile.NotPlaylist, of(JSONObject().put("gz", PhoneRelay.b64(ByteArray(40) { 0x7F }))))
        assertTrue(of(JSONObject().put("text", "#PLAYLIST\n#EXTINF:-1,A\nhttp://h/1")) is PhoneFile.Playlist)
    }

    @Test
    fun aFileSavedInAnotherEncodingIsAListToo() {
        val marked = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.toByteArray(Charsets.UTF_16LE)
        for (bytes in listOf(marked, list.toByteArray(charset("windows-1251")), list.replace("\n", "\r").toByteArray())) {
            val out = java.io.ByteArrayOutputStream()
            java.util.zip.DeflaterOutputStream(out, java.util.zip.Deflater(9, true)).use { it.write(bytes) }
            val sent = JSONObject().put("kind", "file").put("gz", PhoneRelay.b64(out.toByteArray()))
            assertTrue(PhoneFile.of(sent) is PhoneFile.Playlist)
        }
    }

    @Test
    fun aFileIsCountedWhileItUnpacks() {
        val sent = JSONObject().put("kind", "file").put("gz", deflated(list + "x".repeat(5_000)))
        assertEquals(PhoneFile.TooLarge, PhoneFile.of(sent, max = 1_000))
        assertTrue(PhoneFile.of(sent, max = 10_000) is PhoneFile.Playlist)
        assertEquals(PhoneFile.TooLarge, PhoneFile.of(JSONObject().put("kind", "file").put("text", list), max = 10))
    }

    @Test
    fun aFileOfAnotherCodeOrWithNoKeyIsNotTaken() {
        val json = JSONObject().put("kind", "file").put("text", list).toString()
        assertNull(PhoneRelay.receivedFile(code, file("222222", json)))
        assertNull(PhoneRelay.receivedFile(PhoneRelay.Code("111111", "s", 0L), file("111111", json)))
        assertNull(PhoneRelay.receivedFile(code, seal("111111", playlist)))
        assertNull(PhoneRelay.receivedFile(code, JSONObject().put("kind", "backup").put("text", list)))
    }

    private val answer = 200 to JSONObject("""{"code":"123456","secret":"s","until":0}""")
    private val first = RelayWay.FIRST
    private val second = RelayWay("2", "second.example/pair")
    private val none: suspend () -> List<RelayWay> = { emptyList() }

    @Test
    fun aRefusedCertificateGoesToPlainHttpAtOnceAndWithoutTheShortKey() = runTest {
        val tries = mutableListOf<Boolean>()
        val code = PhoneRelay.newCode(listOf(first), none) { _, plain ->
            tries += plain
            if (plain) answer else throw javax.net.ssl.SSLHandshakeException("Trust anchor not found")
        }!!
        assertEquals(listOf(false, true), tries)
        assertEquals(0L, currentTime)
        assertTrue(code.plain)
        assertEquals(32, code.key?.size)
        assertNull(code.typed)
    }

    @Test
    fun httpsThatAnswersKeepsTheShortKey() = runTest {
        val code = PhoneRelay.newCode(listOf(first), none) { _, plain ->
            if (plain) error("not asked") else answer
        }!!
        assertFalse(code.plain)
        assertEquals(8, code.typed?.length)
    }

    @Test
    fun aSilentFirstAddressCostsASecondAndTheCodeBelongsToTheSecond() = runTest {
        var missed = false
        val code = PhoneRelay.codeOnceReachable({ listOf(first, second) }, none, { missed = true }) { way, _ ->
            if (way == first) kotlinx.coroutines.awaitCancellation() else answer
        }
        assertEquals(second, code.way)
        assertEquals(1_000L, currentTime)
        assertFalse(missed)
        assertTrue(code.pageUrl.startsWith("https://skmate.uz/add/?c=123456&s=2&f=1#k="))
    }

    @Test
    fun theSecondAddressIsLeftAloneWhileTheFirstAnswers() = runTest {
        val asked = mutableListOf<RelayWay>()
        val code = PhoneRelay.newCode(listOf(first, second), none) { way, _ ->
            asked += way
            kotlinx.coroutines.delay(500)
            answer
        }!!
        assertEquals(listOf(first), asked)
        assertFalse(code.pageUrl.contains("&s="))
    }

    @Test
    fun anAddressOnlyTheSiteKnowsIsAskedToo() = runTest {
        val fresh: suspend () -> List<RelayWay> = {
            kotlinx.coroutines.delay(300)
            listOf(first, second)
        }
        val code = PhoneRelay.newCode(listOf(first), fresh) { way, _ ->
            if (way == first) kotlinx.coroutines.awaitCancellation() else answer
        }
        assertEquals(second, code?.way)
        assertEquals(300L, currentTime)
    }

    @Test
    fun whenEveryAddressIsSilentTheOtherWayIsOfferedWithinSeconds() = runTest {
        var missedAt = -1L
        val asking = launch {
            val onMiss = { if (missedAt < 0) missedAt = currentTime }
            PhoneRelay.codeOnceReachable({ listOf(first, second) }, none, onMiss) { _, _ ->
                kotlinx.coroutines.awaitCancellation()
            }
        }
        advanceTimeBy(60_000)
        assertTrue(asking.isActive) // the service is still asked, however long it takes
        asking.cancel()
        assertEquals(4_000L, missedAt)
    }

    @Test
    fun aRefusedNetworkOffersTheOtherWayAtOnce() = runTest {
        var missedAt = -1L
        val asking = launch {
            val onMiss = { if (missedAt < 0) missedAt = currentTime }
            PhoneRelay.codeOnceReachable({ listOf(first, second) }, none, onMiss) { _, _ ->
                throw java.net.ConnectException("refused")
            }
        }
        advanceTimeBy(10_000)
        asking.cancel()
        assertEquals(1_000L, missedAt)
    }

    @Test
    fun aTvWhoseNetworkComesUpLateGetsItsCodeSoonAfter() = runTest {
        val networkAt = 6_000L
        val code = PhoneRelay.codeOnceReachable({ listOf(first) }, none, {}) { _, _ ->
            if (currentTime < networkAt) throw java.net.UnknownHostException("no network yet") else answer
        }
        assertEquals("123456", code.code)
        assertTrue("the code came at $currentTime ms", currentTime <= networkAt + 5_000L)
    }

    private val file = """[{ "id": "1", "base": "nutrokstore.xyz/skmate/tv/pair" },""" +
        """{ "id": "2", "base": "second.example/pair" }]"""

    @Test
    fun theAddressThatGaveTheLastCodeIsAskedFirst() {
        val ways = RelayWays(memoryPrefs())
        assertEquals(listOf(first), ways.known())
        ways.came(file)
        assertEquals(listOf(first, second), ways.known())
        ways.answered(second)
        assertEquals(listOf(second, first), ways.known())
    }

    @Test
    fun aBrokenListChangesNothing() {
        val ways = RelayWays(memoryPrefs())
        ways.came(file)
        val schemed = """[{"id":"3","base":"https://a.example/p"}]"""
        for (bad in listOf("", "<html>blocked</html>", "{}", "[]", schemed)) {
            assertEquals(emptyList<RelayWay>(), ways.came(bad))
        }
        assertEquals(listOf(first, second), ways.known())
        val mixed = """[null,{"id":"x y","base":"a.b"},{"id":"3","base":"a.b/../c"},{"id":"5","base":"user@a.b"},""" +
            """{"id":"6","base":"a.b:8443/p","more":1}]"""
        assertEquals(listOf(RelayWay("6", "a.b:8443/p")), RelayWays.parse(mixed))
        // A list that forgot the first address: the built-in one stays the last to ask.
        ways.came(mixed)
        assertEquals(listOf(RelayWay("6", "a.b:8443/p"), first), ways.known())
    }

    @Test
    fun aClockThatIsOffDoesNotEndTheCode() {
        val now = 1_700_000_000_000L
        assertEquals(now + 500_000, PhoneRelay.lifeEnd(now + 500_000, now))
        assertEquals(now + 600_000, PhoneRelay.lifeEnd(now - 86_400_000, now))
        assertEquals(now + 600_000, PhoneRelay.lifeEnd(now + 86_400_000, now))
    }

    @Test
    fun aKeptCodeRemembersItsWay() {
        val until = System.currentTimeMillis() + 500_000
        val prefs = memoryPrefs()
        PhoneRelay.save(prefs, PhoneRelay.Code("123456", "s", until, key, plain = true))
        val plain = PhoneRelay.restore(prefs, 45_000)!!
        assertTrue(plain.plain)
        assertNull(plain.typed)
        PhoneRelay.save(prefs, PhoneRelay.Code("123456", "s", until, key, "ABCD2345"))
        assertFalse(PhoneRelay.restore(prefs, 45_000)!!.plain)
        PhoneRelay.save(prefs, PhoneRelay.Code("123456", "s", until, key, "ABCD2345", way = second))
        assertEquals(second, PhoneRelay.restore(prefs, 45_000)!!.way)
        PhoneRelay.save(prefs, PhoneRelay.Code("123456", "s", until, key))
        assertNull(PhoneRelay.restore(prefs, 45_000)) // an older build's code: no short key to show
        PhoneRelay.save(prefs, null)
        assertNull(PhoneRelay.restore(prefs, 45_000))
    }

    @Test
    fun aCodeKeptWithoutAnAddressIsOfTheFirstOne() {
        val prefs = memoryPrefs()
        val until = System.currentTimeMillis() + 500_000
        prefs.edit().putString("code", "123456").putString("secret", "s").putLong("until", until)
            .putString("key", PhoneRelay.b64(key)).putString("typed", "ABCD2345").putBoolean("plain", false).apply()
        assertEquals(first, PhoneRelay.restore(prefs, 45_000)!!.way)
    }

    /** Preferences in memory: only the calls the kept code makes. */
    private fun memoryPrefs(): SharedPreferences {
        val kept = mutableMapOf<Any?, Any?>()
        fun <T> fake(type: Class<T>, call: (self: Any, name: String, args: List<Any?>) -> Any?): T = type.cast(
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, m, args -> call(self, m.name, args.orEmpty().toList()) },
        )!!
        val editor = fake(SharedPreferences.Editor::class.java) { self, name, args ->
            when {
                name == "clear" -> kept.clear()
                name.startsWith("put") -> kept[args[0]] = args[1]
            }
            if (name == "apply") null else self
        }
        return fake(SharedPreferences::class.java) { _, name, args -> if (name == "edit") editor else kept[args[0]] ?: args[1] }
    }

    @Test
    fun aCodeWithoutAKeyTakesTheOpenWayOnly() {
        val old = PhoneRelay.Code("111111", "s", 0L)
        assertEquals("http://h.tv/list.m3u", PhoneRelay.received(old, JSONObject(playlist))?.server)
        assertNull(PhoneRelay.received(old, seal("111111", playlist)))
    }
}
