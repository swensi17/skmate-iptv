package tv.own.owntv.core.update

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/** The newest version when GitHub's API gives this address no answer (chat #5436: "the check failed (403)"). */
class LatestReleaseTest {
    private val repo = "swensi17/skmate-iptv"
    private val api = "https://api.github.com/repos/$repo/releases/latest"
    private val home = "https://github.com/$repo/releases"
    private val sum = "ab".repeat(32)
    private val asked = mutableListOf<String>()

    private class Answer(val code: Int, val body: String = "", val location: String? = null)

    /** Answers from [answers] and never goes to the network; an address without an answer is unreachable. */
    private fun client(answers: Map<String, Answer>) = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        asked += url
        val answer = answers[url] ?: throw IOException("unreachable: $url")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(answer.code).message("-")
            .apply { answer.location?.let { header("Location", it) } }
            .body(answer.body.toResponseBody()).build()
    }.build()

    private fun pages(version: String = "2.9.22", sums: Answer? = Answer(200, sumsOf(version))) = buildMap {
        put("$home/latest", Answer(302, location = "$home/tag/v$version"))
        sums?.let { put("$home/download/v$version/SHA256SUMS.txt", it) }
    }

    private fun sumsOf(version: String) = listOf("-v$version-arm", "-v$version-x86_64", "")
        .joinToString("\n", postfix = "\n") { "$sum  SkMate-IPTV$it.apk" }

    private fun find(answers: Map<String, Answer>, abi: ReleaseAbi = ReleaseAbi.ARM, installed: String = "2.9.21") =
        LatestRelease(client(answers), repo) { abi }.find(installed)

    @Test
    fun `a refused address takes the version its file and its sum from the pages`() {
        for (code in listOf(403, 429, 502)) {
            val found = find(pages() + (api to Answer(code)))!!
            assertEquals("2.9.22", found.version)
            assertEquals("$home/download/v2.9.22/SkMate-IPTV-v2.9.22-arm.apk", found.apkUrl)
            assertEquals(sum, found.sha256)
        }
    }

    @Test
    fun `so does one the api cannot be reached from or gets a provider's page`() {
        assertEquals("2.9.22", find(pages())?.version)
        assertEquals("2.9.22", find(pages() + (api to Answer(200, "<html>blocked</html>")))?.version)
    }

    @Test
    fun `without the file of sums nothing is offered and the refusal is told`() {
        val page = Answer(200, "<html></html>")
        for (sums in listOf(Answer(404), Answer(500), page, Answer(200, "$sum  other.apk\n"), null)) {
            val answers = pages(sums = sums) + (api to Answer(403))
            assertEquals(403, assertThrows(CheckHttpException::class.java) { find(answers) }.code)
        }
    }

    @Test
    fun `the installed version needs no file`() {
        val found = find(pages(version = "2.9.21", sums = null) + (api to Answer(403)))
        assertEquals("2.9.21", found?.version)
        assertEquals(listOf(api, "$home/latest"), asked)
    }

    @Test
    fun `a page that leads elsewhere is not a version`() {
        for (place in listOf("https://github.com/login", "https://example.com/tag/v9.9.9", "$home/tag/nightly", null)) {
            val answers = mapOf(api to Answer(403), "$home/latest" to Answer(302, location = place))
            assertThrows(CheckHttpException::class.java) { find(answers) }
        }
    }

    @Test
    fun `an api that answers is not asked twice`() {
        val url = "$home/download/v2.9.22/a-arm.apk"
        val asset = """{"name":"a-arm.apk","browser_download_url":"$url","digest":"sha256:$sum"}"""
        val body = """{"tag_name":"v2.9.22","body":"what is new","assets":[$asset]}"""
        val found = find(mapOf(api to Answer(200, body)))!!
        assertEquals("what is new", found.notes)
        assertEquals(sum, found.sha256)
        assertEquals(listOf(api), asked)
        val answers = pages() + (api to Answer(200, body))
        assertThrows(NoCompatibleApkException::class.java) { find(answers, ReleaseAbi.X86_64) }
        assertNull(find(mapOf(api to Answer(404))))
    }

    @Test
    fun `on Android 6 a release without its file is no update and no failure`() {
        val url = "$home/download/v2.9.22/a-arm.apk"
        val body = """{"tag_name":"v2.9.22","assets":[{"name":"a-arm.apk","browser_download_url":"$url"}]}"""
        assertNull(find(mapOf(api to Answer(200, body)), ReleaseAbi.ANDROID6))
        assertEquals("2.9.21", find(pages() + (api to Answer(403)), ReleaseAbi.ANDROID6)?.version)
        assertTrue(ReleasePages(client(pages()), repo).list(ReleaseAbi.ANDROID6, pages = 5).isEmpty())
    }

    @Test
    fun `on Android 6 the pages give its own file`() {
        val name = "SkMate-IPTV-v2.9.22-tv-android6.apk"
        val found = find(pages(sums = Answer(200, sumsOf("2.9.22") + "$sum  $name\n")) + (api to Answer(403)), ReleaseAbi.ANDROID6)
        assertEquals("$home/download/v2.9.22/$name", found?.apkUrl)
    }

    @Test
    fun `a 64 bit install takes the 32 bit file of a release without its own`() {
        val pages = ReleasePages(client(pages()), repo)
        assertTrue(pages.file("2.9.22", ReleaseAbi.ARM64)!!.apkUrl.endsWith("-arm.apk"))
        assertTrue(pages.file("2.9.22", ReleaseAbi.X86_64)!!.apkUrl.endsWith("-x86_64.apk"))
    }

    private fun feed(vararg versions: String) = Answer(
        200,
        versions.joinToString("", "<feed>", "</feed>") {
            "<entry>\n    <id>tag:github.com,2008:Repository/1439118214/$it</id>\n" +
                "    <updated>2026-12-26T17:05:20Z</updated>\n<content>&lt;entry&gt;&lt;id&gt;</content></entry>"
        },
    )

    @Test
    fun `the list of versions is read off the pages one after another`() {
        val answers = mapOf(
            "$home.atom" to feed("v2.9.21", "v2.9.20"),
            "$home.atom?after=v2.9.20" to feed("v2.9.19", "nightly"),
            "$home.atom?after=v2.9.19" to feed(),
        )
        val found = ReleasePages(client(answers), repo).list(ReleaseAbi.ARM, pages = 5)
        assertEquals(listOf("2.9.21", "2.9.20", "2.9.19"), found.map { it.version })
        assertTrue(found.all { it.fromPage && it.sha256 == null })
        val cut = ReleasePages(client(answers - "$home.atom?after=v2.9.20"), repo).list(ReleaseAbi.ARM, pages = 5)
        assertEquals(listOf("2.9.21", "2.9.20"), cut.map { it.version })
        assertEquals(1_798_304_720_000L, found.first().publishedAtMs)
        val kept = AppRelease("2.9.20", 1L, "u", 42L, sum)
        val joined = ReleaseList.joined(listOf(kept), found)
        assertEquals(listOf("2.9.21", "2.9.20", "2.9.19"), joined.map { it.version })
        assertEquals(kept, joined[1])
    }

    @Test
    fun `the app's own looks use the last answer for a few hours`() {
        val file = File.createTempFile("answer", ".json")
        var now = 1_000_000_000_000L
        val answer = UpdateAnswer(file) { now }
        assertNull(answer.fresh())
        val info = UpdateManager.UpdateInfo("2.9.22", "n", "u", sum)
        answer.keep(info)
        now += 2 * 3_600_000L
        assertEquals(info, answer.fresh()?.info)
        now += 3_600_000L
        assertNull(answer.fresh())
        answer.keep(null)
        assertNull(answer.fresh()!!.info)
        now -= 1
        assertNull(answer.fresh())
        file.delete()
    }
}
