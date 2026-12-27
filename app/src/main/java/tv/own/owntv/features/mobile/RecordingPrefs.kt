package tv.own.owntv.features.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import tv.own.owntv.core.recording.RecordingGallery
import tv.own.owntv.device.Device

/** What the phone does with a recording once it is made. */
internal object RecordingPrefs {
    private const val FILE = "phone_recordings"
    private const val TO_GALLERY = "to_gallery"
    private var prefs: SharedPreferences? = null
    private var chosen by mutableStateOf<Boolean?>(null)

    /** A copy of every new recording goes to the gallery: on until the viewer turns it off. */
    var toGallery: Boolean
        get() = chosen ?: prefs?.getBoolean(TO_GALLERY, true) ?: true
        set(value) {
            chosen = value
            prefs?.edit { putBoolean(TO_GALLERY, value) }
        }

    /** At the start of the process: a recording may end with no page of the app open. */
    fun start(context: Context, gallery: RecordingGallery) {
        val app = context.applicationContext
        prefs = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        gallery.auto = {
            Device.init(app)
            Device.mobile && toGallery
        }
    }
}
