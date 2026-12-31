package tv.own.owntv.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A function marked read-only has no group of its own, yet the compiler remembers every lambda made in it: that took
 * the place of what the caller remembers, and the app closed as soon as the frame of the focus was a thin one.
 */
class ReadOnlyComposableTest {
    @Test
    fun `a read-only composable remembers nothing`() {
        val marked = sources().flatMap { file -> bodies(file.readText()).map { file.name to it } }
        assertTrue("the sources are found", marked.isNotEmpty())
        assertEquals(emptyList<String>(), marked.flatMap { (name, body) -> kept(body).map { "$name: $it" } })
    }

    @Test
    fun `what broke the frame is seen`() {
        val body = "\nfun Modifier.ring(on: Boolean): Modifier {\n    return drawWithContent { drawContent() }"
        assertEquals(listOf("drawWithContent"), kept(body))
        assertEquals(emptyList<String>(), kept("\n    get() = LocalOwn.current ?: colors.let { it.primary }"))
    }

    private fun sources(): List<File> {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "engine").isDirectory }
        return listOf("app/src/main/java", "engine").map { File(root, it) }
            .flatMap { it.walkTopDown().filter { file -> file.extension == "kt" && "main" in file.path }.toList() }
    }

    private fun bodies(text: String) =
        text.split("\n@ReadOnlyComposable", " @ReadOnlyComposable").drop(1).map { it.split(DeclarationEnd).first() }

    private fun kept(body: String): List<String> =
        LambdaTaker.findAll(body).map { it.groupValues[1] }.filterNot { it in Inlined }.toList() +
            listOf("remember").filter { it in body }

    private companion object {
        val DeclarationEnd = Regex("\\n\\s*\\n|\\n\\}")

        /** A call that takes a lambda; a capital is the type the body follows. */
        val LambdaTaker = Regex("\\b([a-z]\\w*)(?:\\s*\\((?:[^()]|\\([^()]*\\))*\\))?\\s*\\{")

        /** Written in place by the compiler: no lambda is left of them. */
        val Inlined = setOf(
            "let", "run", "also", "apply", "with", "takeIf", "takeUnless", "when", "if", "else", "for", "while", "get",
            "forEach", "map", "any", "all", "none", "first", "firstOrNull", "maxOf", "minOf",
        )
    }
}
