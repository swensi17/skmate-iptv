package tv.own.owntv.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {

    private fun points(vararg text: String) = text.map { NoteLine(NoteLine.Kind.POINT, it) }

    @Test
    fun `only what is new is shown, wherever the files stand`() {
        val notes = """
            ## skmate iptv 2.9.33 · stable

            ### какой файл скачать
            - телефон или планшет: [SkMate-Phone-arm64.apk](https://github.com/a/b/releases/download/v2/SkMate-Phone-arm64.apk)

            ### что нового
            - приложение открывается с любой **рамкой**, [подробнее](https://example.org/a)
            - полный список: https://github.com/a/b/blob/main/CHANGELOG.md

            ### windows и linux, сборка 0.1.9
            - linux: `chmod +x SkMate-IPTV-linux.AppImage`, sha-256 ${"8a".repeat(32)}
        """.trimIndent().replace("\n", "\r\n")
        val shown = ReleaseNotes.read(notes)
        assertEquals(points("приложение открывается с любой **рамкой**, подробнее"), shown)
    }

    @Test
    fun `an old release without that section is shown clean`() {
        val notes = """
            ## skmate iptv 2.4.1

            ### новое
            - поиск по `имени`

            ###### исправлено
            * звук

            ### файлы
            - SkMate-IPTV.apk: arm
            для старых версий
        """.trimIndent()
        val heading = { text: String -> NoteLine(NoteLine.Kind.HEADING, text) }
        assertEquals(
            listOf(heading("новое")) + points("поиск по имени") + heading("исправлено") + points("звук"),
            ReleaseNotes.read(notes),
        )
    }

    @Test
    fun `marks, addresses and sums never reach the screen`() {
        val notes = "# один\n- [a](https://x.y/z) <https://q.w> и www.e.r\n![кадр](https://x.y/k.png)\n#### два\nтекст ${"0f".repeat(32)}"
        val all = ReleaseNotes.read(notes).joinToString("\n") { it.text }
        listOf("](", "http", "www", "#", "`", "0f0f", "<", ">").forEach { assertTrue("$it in $all", it !in all) }
        assertEquals("один\na и\nдва\nтекст", all)
    }

    @Test
    fun `nothing to say gives nothing`() {
        assertEquals(emptyList<NoteLine>(), ReleaseNotes.read(""))
        assertEquals(emptyList<NoteLine>(), ReleaseNotes.read("\n### что нового\n\n"))
    }
}
