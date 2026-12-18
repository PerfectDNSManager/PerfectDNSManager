package app.perfectdnsmanager.data

import android.content.SharedPreferences
import androidx.core.content.edit

/** Unlike protocol visibility, these two options change the live VPN. */
internal object AdvancedSettings {
    const val MASTER = "advanced_features_enabled"
    const val FILTER = DnsPrefilterRepository.PREFIX + "enabled"
    const val TRANSPORT = "antidpi_enabled"

    fun enabled(prefs: SharedPreferences) = prefs.getBoolean(MASTER, false)

    fun pause(editor: SharedPreferences.Editor) {
        editor.putBoolean(FILTER, false).putBoolean(TRANSPORT, false)
    }

    fun pauseIfHidden(prefs: SharedPreferences) {
        if (!enabled(prefs) && (prefs.getBoolean(FILTER, false) || prefs.getBoolean(TRANSPORT, false))) {
            prefs.edit { pause(this) }
        }
    }
}
