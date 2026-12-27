package tv.own.owntv.core.content

import java.text.Normalizer
import java.util.Locale
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.entity.CategoryEntity

/**
 * Conservative parental-control classifier for provider category/folder names.
 *
 * IPTV protocols expose a category name, but no dependable adult flag. Keep this classifier
 * category-only: applying these words to programme or movie titles would create false positives
 * such as "Sex and the City". Provider categories classified here are system-hidden for kids
 * profiles; ordinary profile customizations cannot unhide them.
 */
object AdultCategoryClassifier {
    private val safeExceptions = listOf(
        Regex("\\badult\\s+swim\\b"),
    )

    private val adultMarkers = listOf(
        Regex("(?:^|\\s)(?:18\\+|\\+18|21\\+|\\+21)(?:$|\\s)"),
        Regex("\\b(?:adult|adults|xxx|porn|porno|pornography|erotic|erotica|erotik|sex|sexy|playboy|hustler|redlight)\\b"),
        Regex("\\b(?:adulte|adultes|adulto|adultos|adulti|volwassenen|vuxen|voksne|aikuisille)\\b"),
        Regex("\\b(?:dla\\s+doros.ych|pro\\s+dospele|pro\\s+dospely|fur\\s+erwachsene|para\\s+adultos)\\b"),
        Regex("(?:yetiskin|для\\s+взрослых|взрослые|للكبار|بالغين|成人|成年人|성인)"),
        Regex("\\brated\\s+r\\b"),
        Regex("\\b(?:nsfw|hentai|brazzers|dorcel|penthouse|milf|18plus|xxl\\s+adult|for\\s+adults)\\b"),
        // Word starts (Cyrillic has no \b), so any ending or a typo after the root still counts: ru, uk, uz, kk.
        Regex("(?:^|\\s)(?:эрот|еротик|порн|секс|интим|клубничк|для\\s+дорослих|дорослі|взросл|ххх|ночн\\S*\\s+клуб|18\\s+плюс)"),
        Regex("(?:^|\\s)(?:erot|porn|xxx|hentai|nsfw|adult|18plus|kattalar\\s+uchun|ересек|kattalarga)"),
    )

    /**
     * Channel names that are adult whatever group the provider put them in (a Playboy channel among the films):
     * brand names and plain words only, never a film title.
     */
    private val adultChannels = listOf(
        Regex(
            "\\b(?:playboy|hustler|brazzers|dorcel|penthouse|redlight|private\\s+tv|vivid|babes\\s+tv|passion\\s+xxx|" +
                "barely\\s+legal|xxx|porn|porno|erotic|erotica|erotik|eroxxx|hot\\s+pleasure|reality\\s+kings|nsfw)\\b",
        ),
        Regex("(?:^|\\s)(?:эрот|порн|русская\\s+ночь|о\\s+ля\\s+ля|шалун|ххх|интим\\s+тв|erot|porn|playboy|brazzers|hustler|dorcel)"),
        Regex("(?:^|\\s)(?:18\\+|\\+18|21\\+)(?:$|\\s)"),
    )

    /** Asked for every channel of every list, so each name is looked at once. */
    private val channelAnswers = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** The same for the groups: a menu of hundreds is asked about on every change of a playlist. */
    private val categoryAnswers = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    private val marks = Regex("\\p{M}+")
    private val punctuation = Regex("[^\\p{L}\\p{N}+]")
    private val spaces = Regex("\\s+")

    fun isAdult(categoryName: String?): Boolean {
        if (categoryName.isNullOrBlank()) return false
        return categoryAnswers.getOrPut(categoryName) { looksAdult(categoryName) }
    }

    private fun looksAdult(categoryName: String): Boolean {
        val raw = compact(categoryName.lowercase(Locale.ROOT))
        val withoutMarks = Normalizer.normalize(categoryName, Normalizer.Form.NFKD)
            .replace(marks, "")
        val normalized = compact(withoutMarks.lowercase(Locale.ROOT))
        return listOf(raw, normalized).distinct().any { candidate ->
            val withoutSafePhrases = safeExceptions.fold(candidate) { value, exception ->
                exception.replace(value, " ")
            }
            adultMarkers.any { it.containsMatchIn(withoutSafePhrases) }
        }
    }

    /**
     * Whether a group is for adults: the viewer's own word first, then its name. On a kids profile nobody can say
     * that a group named so is not.
     */
    fun isAdult(category: CategoryEntity, isKidsProfile: Boolean, profileId: Long = AdultLock.activeProfile): Boolean =
        isAdult(category.name, AdultLock.groupMark(category.mediaType, CustomizeKeys.category(category), profileId), isKidsProfile)

    fun isAdult(name: String, mark: Boolean?, isKidsProfile: Boolean): Boolean =
        mark == true || ((mark == null || isKidsProfile) && isAdult(name))

    /** Whether a channel is for adults by its own name, whatever its group. */
    fun isAdultChannel(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return channelAnswers.getOrPut(name) {
            val plain = compact(name.lowercase(Locale.ROOT))
            adultChannels.any { it.containsMatchIn(plain) }
        }
    }

    /** Whether a profile is kept away from adult categories now: a kids one always, any other while [AdultLock] is closed. */
    fun hidesAdult(isKidsProfile: Boolean): Boolean = isKidsProfile || AdultLock.locked.value

    /** Category ids hidden by either profile customization or the kids-profile system policy. */
    fun hiddenCategoryIds(
        categories: List<CategoryEntity>,
        customizedHiddenKeys: Set<String>,
        isKidsProfile: Boolean,
    ): Set<Long> = categories.asSequence()
        .filter { category ->
            CustomizeKeys.category(category) in customizedHiddenKeys ||
                (hidesAdult(isKidsProfile) && isAdult(category, isKidsProfile))
        }
        .mapTo(linkedSetOf()) { it.id }

    /** Final access check for playback, saved files and deep links that bypass visible lists. */
    suspend fun allows(
        profileId: Long,
        categoryId: Long?,
        profileDao: ProfileDao,
        categoryDao: CategoryDao,
    ): Boolean {
        if (profileId < 0L) return false
        val profile = profileDao.getById(profileId) ?: return false
        if (!hidesAdult(profile.isKids)) return true
        val category = categoryId?.let { categoryDao.getById(it) } ?: return true
        return !isAdult(category, profile.isKids, profileId)
    }

    private fun compact(value: String): String = value
            .replace(punctuation, " ")
            .replace(spaces, " ")
            .trim()
}
