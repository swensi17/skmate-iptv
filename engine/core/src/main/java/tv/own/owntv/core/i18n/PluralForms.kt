package tv.own.owntv.core.i18n

import java.util.Locale

/**
 * Which form of a plural a whole number takes, for the languages packed as files: Android 6 keeps its own rules to
 * itself (`android.icu` came with Android 7). From the plural rules of Unicode CLDR.
 */
internal object PluralForms {
    private val NO_FORMS = setOf("ja", "ko", "zh")
    private val ZERO_AS_ONE = setOf("fr", "hi", "bn")

    fun of(locale: Locale, quantity: Int): String {
        val language = locale.language
        // Portugal says "0" as many, Brazil as one.
        val zeroAsOne = language in ZERO_AS_ONE || (language == "pt" && locale.country != "PT")
        return when {
            language in NO_FORMS -> OTHER
            language == "ar" -> arabic(quantity)
            language == "pl" -> polish(quantity)
            quantity == 1 || (quantity == 0 && zeroAsOne) -> ONE
            language == "cs" && quantity in FEW -> "few"
            else -> OTHER
        }
    }

    private fun polish(quantity: Int): String = when {
        quantity == 1 -> ONE
        quantity % TEN in FEW && quantity % HUNDRED !in TEENS -> "few"
        else -> "many"
    }

    private fun arabic(quantity: Int): String = when {
        quantity == 0 -> "zero"
        quantity == 1 -> ONE
        quantity == 2 -> "two"
        quantity % HUNDRED in ARABIC_FEW -> "few"
        quantity % HUNDRED > ARABIC_FEW.last -> "many"
        else -> OTHER
    }

    private const val ONE = "one"
    private const val OTHER = "other"
    private const val TEN = 10
    private const val HUNDRED = 100
    private val FEW = 2..4
    private val TEENS = 12..14
    private val ARABIC_FEW = 3..10
}
