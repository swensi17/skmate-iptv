package tv.own.owntv.features.update

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri

/**
 * Opens the system's own question about removing this app; a TV without one gets the app's page in the system
 * settings, with the same button on it. The answer is the viewer's: nothing here removes anything.
 */
internal object AppRemoval {
    fun ask(context: Context) {
        val self = "package:${context.packageName}".toUri()
        listOf(Intent(Intent.ACTION_DELETE, self), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self))
            .firstOrNull { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }
}
