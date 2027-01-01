package tv.own.owntv.core.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseListTest {

    private val repo = "swensi17/skmate-iptv"
    private val sum = "ab".repeat(32)

    private val ours = "https://github.com/$repo"

    private fun asset(tag: String, name: String, home: String = ours, digest: String? = "sha256:$sum") =
        """{"name":"$name","size":42,"digest":${digest?.let { "\"$it\"" }},
            "browser_download_url":"$home/releases/download/$tag/$name"}"""

    private fun release(tag: String, vararg assets: String, extra: String = "") =
        """{"tag_name":"$tag","published_at":"2026-12-01T10:00:00Z"$extra,"assets":[${assets.joinToString(",")}]}"""

    private fun list(vararg releases: String, abi: ReleaseAbi = ReleaseAbi.ARM) =
        ReleaseList.parse("[${releases.joinToString(",")}]", repo, abi)

    @Test
    fun `newest first by the numbers`() {
        val found = list(
            release("v2.9.19", asset("v2.9.19", "a-arm.apk")),
            release("v2.10.0", asset("v2.10.0", "a-arm.apk")),
            release("v2.7.7", asset("v2.7.7", "a-arm.apk")),
        )
        assertEquals(listOf("2.10.0", "2.9.19", "2.7.7"), found.map { it.version })
    }

    @Test
    fun `each processor gets its own file with its size and sum`() {
        val files = listOf("x-arm.apk", "x-arm64.apk", "x-x86_64.apk").map { asset("v2.7.7", it) }
        val both = release("v2.7.7", *files.toTypedArray())
        val arm64 = list(both, abi = ReleaseAbi.ARM64).single()
        assertTrue(arm64.apkUrl.endsWith("/v2.7.7/x-arm64.apk"))
        assertEquals(42L, arm64.bytes)
        assertEquals(sum, arm64.sha256)
        assertTrue(list(both, abi = ReleaseAbi.X86_64).single().apkUrl.endsWith("x-x86_64.apk"))
    }

    @Test
    fun `a version without a file for this device is not offered`() {
        assertTrue(list(release("v2.0.0", asset("v2.0.0", "a-arm.apk")), abi = ReleaseAbi.X86_64).isEmpty())
        assertTrue(list(release("v2.0.0", asset("v2.0.0", "SHA256SUMS.txt"))).isEmpty())
    }

    @Test
    fun `drafts, trial builds and odd tags are left out`() {
        val apk = asset("v3.0.0", "a-arm.apk")
        assertTrue(
            list(
                release("v3.0.0", apk, extra = ",\"draft\":true"),
                release("v3.0.0", apk, extra = ",\"prerelease\":true"),
                release("nightly", apk),
                release("v3.0.0-rc1", apk),
            ).isEmpty(),
        )
    }

    @Test
    fun `a file from anywhere else is never taken`() {
        for (home in listOf("https://example.com/$repo", "https://github.com/other/app")) {
            assertTrue(list(release("v2.7.7", asset("v2.7.7", "a-arm.apk", home = home))).isEmpty())
        }
    }

    @Test
    fun `a missing or odd sum is no sum`() {
        assertNull(list(release("v2.7.7", asset("v2.7.7", "a-arm.apk", digest = null))).single().sha256)
        assertNull(list(release("v2.7.7", asset("v2.7.7", "a-arm.apk", digest = "md5:12"))).single().sha256)
    }

    @Test
    fun `versions past the first hundred stay in the list`() {
        val pages = (0..2).map { page ->
            val rows = if (page == 2) 7 else 100
            (1..rows).joinToString(",", "[", "]") { """{"tag_name":"v$page.$it"}""" }
        }
        val asked = mutableListOf<Int>()
        val all = org.json.JSONArray(ReleaseList.everyPage(pages[0], size = 100) { asked += it; pages[it - 1] })
        assertEquals(207, all.length())
        assertEquals(listOf(2, 3), asked)
        assertEquals("[]", ReleaseList.everyPage("[]", size = 100) { error("no second page") })
    }

    @Test
    fun `older, installed and newer`() {
        assertEquals(ReleaseAge.OLDER, ReleaseList.ageOf("2.7.7", "2.9.19"))
        assertEquals(ReleaseAge.INSTALLED, ReleaseList.ageOf("2.9.19", "2.9.19"))
        assertEquals(ReleaseAge.INSTALLED, ReleaseList.ageOf("2.9.0", "2.9-debug"))
        assertEquals(ReleaseAge.NEWER, ReleaseList.ageOf("2.10.0", "2.9.19"))
    }

    @Test
    fun `a taken name in the Download folder is never overwritten`() {
        val folder = File.createTempFile("downloads", "").apply { delete(); mkdirs() }
        try {
            assertEquals("app-v2.7.7.apk", PublicDownloads.freeName(folder, "app-v2.7.7.apk").name)
            File(folder, "app-v2.7.7.apk").writeText("1")
            assertEquals("app-v2.7.7 (1).apk", PublicDownloads.freeName(folder, "app-v2.7.7.apk").name)
        } finally {
            folder.deleteRecursively()
        }
    }
}
