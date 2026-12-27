package tv.own.owntv.core.i18n

import android.content.Context
import android.os.LocaleList
import java.io.IOException
import java.util.Locale

/**
 * The translations the app packs as compressed files instead of resource tables, which Android never lets be
 * compressed: `assets/lang/names` lists the string names, one a line and sorted, and `assets/lang/<qualifier>` holds
 * that language's texts in the same order, parted by [BETWEEN], with [SAME] where the source text stands. A plural's
 * name ends in `#` and its quantity. Written by the build (`PackLanguages` in the app's build script). English and
 * Russian stay resources, so with them nothing here is read at all.
 */
internal object LanguageFiles {
    private const val DIR = "lang"
    private const val NAMES = "names"
    private const val BETWEEN = '\u0000'
    private const val SAME = "\u0001"

    /** Languages whose strings are resources of the app; see `languagesInside` in the build script. */
    private val INSIDE = setOf("en", "ru")

    private var packed: List<String>? = null
    private var kept: Pair<String, LanguageTexts>? = null

    /** The texts for the first of [locales] the app speaks, or null when that one is a resource (or none is). */
    @Synchronized
    fun forLocales(context: Context, locales: LocaleList): LanguageTexts? {
        if (locales.isEmpty || locales[0].language in INSIDE) return null
        val files = packed ?: context.assets.list(DIR).orEmpty().filter { it != NAMES }.also { packed = it }
        val file = choose((0 until locales.size()).map(locales::get), files) ?: return null
        kept?.takeIf { it.first == file }?.let { return it.second }
        return try {
            LanguageTexts(read(context, NAMES).split('\n'), read(context, file).split(BETWEEN).map { it.takeIf { t -> t != SAME } })
                .also { kept = file to it }
        } catch (_: IOException) {
            null
        }
    }

    private fun read(context: Context, name: String): String =
        context.assets.open("$DIR/$name").use { it.readBytes() }.toString(Charsets.UTF_8)

    /** The file for the first locale that has one, as Android picks a `values-` folder; null when a resource comes first. */
    fun choose(locales: List<Locale>, files: List<String>): String? {
        for (locale in locales) {
            if (locale.language in INSIDE || locale.country in PSEUDO) return null
            candidates(locale).firstOrNull(files::contains)?.let { return it }
        }
        return null
    }

    private fun candidates(locale: Locale): List<String> {
        val language = if (locale.language == "no") "nb" else locale.language
        val region = locale.country
        val nearest = when (language) {
            "zh" -> if (locale.script == "Hant" || (locale.script.isEmpty() && region in TRADITIONAL)) "zh-rTW" else "zh-rCN"
            // Portuguese is Brazil's unless it is another country's; Spanish outside Spain is Latin America's.
            "pt" -> if (region.isEmpty() || region == "BR") "pt" else "pt-rPT"
            "es" -> if (region.isEmpty() || region in OLD_WORLD_SPANISH) "es" else "es-rUS"
            else -> language
        }
        return listOf("$language-r$region", nearest, language)
    }

    /** The debug build's made-up locales are resources. */
    private val PSEUDO = setOf("XA", "XB")
    private val TRADITIONAL = setOf("TW", "HK", "MO")
    private val OLD_WORLD_SPANISH = setOf("ES", "GQ", "PH", "EA", "IC")
}

/** One language's texts by name: [names] sorted, [texts] in the same order, null where there is no translation. */
internal class LanguageTexts(private val names: List<String>, private val texts: List<String?>) {
    fun text(name: String): String? = names.binarySearch(name).takeIf { it >= 0 }?.let(texts::getOrNull)

    /** The form for [quantity] (`one`, `few` …), or the one every plural has. */
    fun plural(name: String, quantity: String): String? = text("$name#$quantity") ?: text("$name#other")
}
