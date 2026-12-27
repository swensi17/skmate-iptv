package tv.own.owntv.core.i18n

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Locale runtime helpers. Two operations, both verified against compose-ui 1.11.1 bytecode, AGP
 * 9.2.1 and android-36.1 sources (see `docs/internationalization.md`, "Verified mechanics"):
 *
 *  - [wrap] returns a `Context` whose `Resources` resolve strings for the effective locale list.
 *  - [applyGlobally] sets the process `Locale`/`LocaleList` defaults so `java.text`, `java.time`,
 *    `String.format` and every other `Locale.getDefault()` reader follow the selection.
 *
 * `""` ([SYSTEM_DEFAULT_TAG]) means "follow the current device locale list". The device list is read
 * from `Resources.getSystem().configuration.locales` — the process-wide system singleton — which is
 * used **only** for device-locale metadata here, never for app strings (app strings resolve from the
 * wrapped context). Selecting "System default" is therefore a durable instruction to follow the TV's
 * locale list, not "leave the current app locale unchanged".
 *
 * Android 6 has one locale where later versions have a list: there the list is that one, and the first of ours is set.
 */
object AppLocale {

    /** The stored tag value meaning "follow the current device locale list". */
    const val SYSTEM_DEFAULT_TAG = ""

    /**
     * The effective locale list for [tag]. Empty tag → the device's current locale list. Non-empty
     * tag → the parsed locale primary, followed by the non-duplicate device locales as fallback so
     * date/number formatting and resource fallback still behave naturally.
     */
    fun effectiveLocales(tag: String): List<Locale> {
        val trimmed = tag.trim()
        val deviceLocales = localesOf(Resources.getSystem().configuration)
        if (trimmed.isEmpty()) return deviceLocales
        val primary = Locale.forLanguageTag(trimmed)
        return listOf(primary) + deviceLocales.filter { it != primary }
    }

    /** The languages of [config], the first one first. */
    fun localesOf(config: Configuration): List<Locale> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        config.locales.let { all -> (0 until all.size()).map(all::get) }
    } else {
        @Suppress("DEPRECATION")
        listOfNotNull(config.locale)
    }

    /**
     * A context whose `Resources` carry the effective locale list. `Configuration.setLocales(...)`
     * also writes the `SCREENLAYOUT_LAYOUTDIR` bits, so `ldrtl`-qualified drawables resolve for free.
     * Returns [base] unchanged when the effective list is empty (no locales to apply).
     */
    fun wrap(base: Context, tag: String): Context {
        val locales = effectiveLocales(tag)
        if (locales.isEmpty()) return base
        val own = LanguageFiles.forLocales(base, locales) ?: return configured(base, locales)
        return LanguageContext(configured(base, listOf(own.locale)), own.texts)
    }

    /**
     * [wrap] for `attachBaseContext` of an Activity or the Application, whose base has to stay the system's own
     * context: a receiver is started through it (Android 7 casts it), and an Activity makes its theme of it. The
     * texts are put on by [OwnerLanguage] in the owner's `getResources` instead.
     */
    fun wrapOwner(base: Context, tag: String, language: OwnerLanguage): Context {
        val locales = effectiveLocales(tag)
        if (locales.isEmpty()) return base
        val own = LanguageFiles.forLocales(base, locales)
        language.use(own?.texts)
        return configured(base, own?.let { listOf(it.locale) } ?: locales)
    }

    /**
     * With the texts from a file [locales] is that one language. Of several Android puts first the one the app has
     * resources for, and English would then rule the dates, the plural forms and the side the text begins on.
     */
    private fun configured(base: Context, locales: List<Locale>): Context {
        val config = Configuration(base.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(*locales.toTypedArray()))
        } else {
            config.setLocale(locales.first())
        }
        return base.createConfigurationContext(config)
    }

    /**
     * Applies the effective locale list to the process: `Locale.setDefault` and
     * `LocaleList.setDefault`. Needed for `java.text` / `java.time` / `String.format` and every
     * `Locale.getDefault()` reader — none of which Compose's locals touch. Not needed for
     * `DateFormat.getTimeFormat(ctx)`, which reads the context's own configuration.
     */
    fun applyGlobally(tag: String) {
        val locales = effectiveLocales(tag)
        if (locales.isEmpty()) return
        Locale.setDefault(locales[0])
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) LocaleList.setDefault(LocaleList(*locales.toTypedArray()))
    }

    /**
     * Compose needs localized Resources, but it must not receive the bare ContextImpl returned by
     * createConfigurationContext(). That context is not an Activity: frame-rate matching, WebView
     * theming, and activity launches all depend on being able to unwrap the host Activity.
     *
     * The wrapper keeps the Activity as its base and delegates only resource/assets lookups to the
     * localized configuration context. Theme, window services, application context, and
     * startActivity semantics remain those of the host Activity.
     */
    fun wrapForCompose(base: Context, tag: String): Context {
        val localized = wrap(base, tag)
        val activity = findActivity(base) ?: return localized
        if (localized === base) return base
        return ActivityResourceContext(activity, localized)
    }

    private fun findActivity(context: Context?): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}

/** The language of the texts here: the first of the list, which Android 6 does not have. */
val Configuration.mainLocale: Locale
    get() = AppLocale.localesOf(this).firstOrNull() ?: Locale.getDefault()

/** A localized resource view which still unwraps to the host Activity. */
private class ActivityResourceContext(
    host: Activity,
    private val localized: Context,
) : ContextWrapper(host) {
    override fun getResources(): Resources = localized.resources
    override fun getAssets() = localized.assets
    override fun getTheme() = baseContext.theme
}

/** The language of the Application or of one Activity, for its `attachBaseContext`, `getResources` and theme. */
class OwnerLanguage {
    private var skin: LanguageSkin? = null

    /** The thread the Activity's theme is being made on: it gets the system's own resources. */
    @Volatile private var theming: Thread? = null

    internal fun use(texts: LanguageTexts?) {
        skin = texts?.let(::LanguageSkin)
    }

    fun resources(own: Resources): Resources =
        if (theming === Thread.currentThread()) own else skin?.of(own) ?: own

    fun <T> theme(make: () -> T): T {
        val before = theming
        theming = Thread.currentThread()
        try {
            return make()
        } finally {
            theming = before
        }
    }
}
