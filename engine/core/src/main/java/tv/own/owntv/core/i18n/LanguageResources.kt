@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION", "TooManyFunctions")

package tv.own.owntv.core.i18n

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetFileDescriptor
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.TypedArray
import android.content.res.XmlResourceParser
import android.graphics.Movie
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.icu.text.PluralRules
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.util.TypedValue
import androidx.annotation.RequiresApi
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * [base] with the app's own strings read from a [LanguageTexts]; everything else, the system's and the web view's
 * strings included, is [base]'s. What it has no translation for is [base]'s too, which is the source English.
 *
 * All the public readers are handed on, as androidx's own `ResourcesWrapper` does: the system replaces what stands
 * behind [base] (night, density, a web view's package), and a copy made here would keep the former.
 */
internal class LanguageResources(val base: Resources, private val texts: LanguageTexts) :
    Resources(base.assets, base.displayMetrics, base.configuration) {
    private val found = ConcurrentHashMap<Int, Any>()
    private val forms: (Int) -> String by lazy {
        val locale = base.configuration.mainLocale
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val rules = PluralRules.forLocale(locale)
            fun(quantity: Int): String = rules.select(quantity.toDouble())
        } else {
            fun(quantity: Int): String = PluralForms.of(locale, quantity)
        }
    }

    private inline fun own(id: Int, key: Int, read: (String) -> String?): String? {
        if (id ushr PACKAGE_SHIFT != APP_PACKAGE) return null
        val text = found[key] ?: (read(base.getResourceEntryName(id)) ?: MISSING).also { found[key] = it }
        return text as? String
    }

    private fun text(id: Int): String? = own(id, id) { texts.text(it) }

    override fun getText(id: Int): CharSequence = text(id) ?: base.getText(id)
    override fun getText(id: Int, def: CharSequence?): CharSequence? = text(id) ?: base.getText(id, def)

    override fun getQuantityText(id: Int, quantity: Int): CharSequence {
        val form = forms(quantity)
        // The app has one package, 0x7f, so a plural's forms can have the numbers below it.
        val key = id - ((FORMS.indexOf(form) + 1) shl PACKAGE_SHIFT)
        return own(id, key) { texts.plural(it, form) } ?: base.getQuantityText(id, quantity)
    }

    override fun getTextArray(id: Int): Array<CharSequence> = base.getTextArray(id)
    override fun getStringArray(id: Int): Array<String> = base.getStringArray(id)
    override fun getIntArray(id: Int): IntArray = base.getIntArray(id)
    override fun obtainTypedArray(id: Int): TypedArray = base.obtainTypedArray(id)
    override fun getDimension(id: Int): Float = base.getDimension(id)
    override fun getDimensionPixelOffset(id: Int): Int = base.getDimensionPixelOffset(id)
    override fun getDimensionPixelSize(id: Int): Int = base.getDimensionPixelSize(id)
    override fun getFraction(id: Int, base: Int, pbase: Int): Float = this.base.getFraction(id, base, pbase)
    override fun getDrawable(id: Int): Drawable = base.getDrawable(id)
    override fun getDrawable(id: Int, theme: Resources.Theme?): Drawable = base.getDrawable(id, theme)
    override fun getDrawableForDensity(id: Int, density: Int): Drawable? = base.getDrawableForDensity(id, density)
    override fun getDrawableForDensity(id: Int, density: Int, theme: Resources.Theme?): Drawable? =
        base.getDrawableForDensity(id, density, theme)

    override fun getMovie(id: Int): Movie = base.getMovie(id)
    override fun getColor(id: Int): Int = base.getColor(id)
    override fun getColor(id: Int, theme: Resources.Theme?): Int = base.getColor(id, theme)
    override fun getColorStateList(id: Int): ColorStateList = base.getColorStateList(id)
    override fun getColorStateList(id: Int, theme: Resources.Theme?): ColorStateList = base.getColorStateList(id, theme)

    @RequiresApi(android.os.Build.VERSION_CODES.O)
    override fun getFont(id: Int): Typeface = base.getFont(id)

    @RequiresApi(android.os.Build.VERSION_CODES.Q)
    override fun getFloat(id: Int): Float = base.getFloat(id)
    override fun getBoolean(id: Int): Boolean = base.getBoolean(id)
    override fun getInteger(id: Int): Int = base.getInteger(id)
    override fun getLayout(id: Int): XmlResourceParser = base.getLayout(id)
    override fun getAnimation(id: Int): XmlResourceParser = base.getAnimation(id)
    override fun getXml(id: Int): XmlResourceParser = base.getXml(id)
    override fun openRawResource(id: Int): InputStream = base.openRawResource(id)
    override fun openRawResource(id: Int, value: TypedValue?): InputStream = base.openRawResource(id, value)
    override fun openRawResourceFd(id: Int): AssetFileDescriptor? = base.openRawResourceFd(id)
    override fun getValue(id: Int, outValue: TypedValue?, resolveRefs: Boolean) = base.getValue(id, outValue, resolveRefs)
    override fun getValue(name: String?, outValue: TypedValue?, resolveRefs: Boolean) =
        base.getValue(name, outValue, resolveRefs)

    override fun getValueForDensity(id: Int, density: Int, outValue: TypedValue?, resolveRefs: Boolean) =
        base.getValueForDensity(id, density, outValue, resolveRefs)

    override fun obtainAttributes(set: AttributeSet?, attrs: IntArray?): TypedArray = base.obtainAttributes(set, attrs)
    override fun getDisplayMetrics(): DisplayMetrics = base.displayMetrics
    override fun getConfiguration(): Configuration = base.configuration
    override fun getIdentifier(name: String?, defType: String?, defPackage: String?): Int =
        base.getIdentifier(name, defType, defPackage)

    override fun getResourceName(id: Int): String = base.getResourceName(id)
    override fun getResourcePackageName(id: Int): String = base.getResourcePackageName(id)
    override fun getResourceTypeName(id: Int): String = base.getResourceTypeName(id)
    override fun getResourceEntryName(id: Int): String = base.getResourceEntryName(id)
    override fun parseBundleExtras(parser: XmlResourceParser?, outBundle: Bundle?) = base.parseBundleExtras(parser, outBundle)
    override fun parseBundleExtra(tagName: String?, attrs: AttributeSet?, outBundle: Bundle?) =
        base.parseBundleExtra(tagName, attrs, outBundle)

    private companion object {
        const val PACKAGE_SHIFT = 24
        const val APP_PACKAGE = 0x7f

        val FORMS = listOf("other", "one", "few", "many", "two", "zero")

        /** Looked for and not translated. */
        val MISSING = Any()
    }
}

/** Gives out [LanguageResources] over the resources a context has now: they change when the system swaps its own. */
internal class LanguageSkin(private val texts: LanguageTexts) {
    @Volatile private var made: LanguageResources? = null
    @Volatile private var over: Any? = null

    fun of(resources: Resources): Resources {
        if (resources is LanguageResources) return resources
        made?.takeIf { it.base === resources && over === resources.assets }?.let { return it }
        return LanguageResources(resources, texts).also {
            over = resources.assets
            made = it
        }
    }
}

/** [base] speaking the language of [texts]. Its theme stays the system's own: that one follows night and density. */
internal class LanguageContext(base: Context, texts: LanguageTexts) : ContextWrapper(base) {
    private val skin = LanguageSkin(texts)
    override fun getResources(): Resources = skin.of(super.getResources())
}
