package tv.own.owntv.core.backup

import android.content.SharedPreferences

/**
 * A file of settings in which every [profile] has its own. What a profile has not chosen stays as the phone had it
 * before the profiles were told apart; without a profile there is only that.
 */
class ProfilePrefs(private val file: SharedPreferences, private val profile: Long) {
    private fun own(key: String): String = if (profile > 0) keyOf(key, profile) else key

    private fun at(key: String): String = own(key).takeIf(file::contains) ?: key

    fun string(key: String): String? = file.getString(at(key), null)
    fun bool(key: String, usual: Boolean): Boolean = file.getBoolean(at(key), usual)
    fun int(key: String, usual: Int): Int = file.getInt(at(key), usual)
    fun float(key: String, usual: Float): Float = file.getFloat(at(key), usual)

    fun put(key: String, value: String) = file.edit().putString(own(key), value).apply()
    fun put(key: String, value: Boolean) = file.edit().putBoolean(own(key), value).apply()
    fun put(key: String, value: Int) = file.edit().putInt(own(key), value).apply()
    fun put(key: String, value: Float) = file.edit().putFloat(own(key), value).apply()

    companion object {
        private const val MARK = '@'

        fun keyOf(key: String, profile: Long): String = "$key$MARK$profile"

        /** Whose the stored [key] is, or null when it is everyone's. */
        fun profileOf(key: String): Long? = key.substringAfterLast(MARK, "").toLongOrNull()

        fun nameOf(key: String): String = if (profileOf(key) == null) key else key.substringBeforeLast(MARK)
    }
}
