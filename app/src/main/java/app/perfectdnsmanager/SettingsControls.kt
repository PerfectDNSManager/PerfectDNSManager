package app.perfectdnsmanager

import android.content.SharedPreferences
import android.widget.CompoundButton
import androidx.core.content.edit

/** Refresh the existing screen without replaying the side effects of user clicks. */
internal class SettingsControls(private val prefs: SharedPreferences) {
    private val buttons = linkedMapOf<String, CompoundButton>()
    private var refreshing = false

    fun bind(button: CompoundButton, key: String, onChange: (Boolean) -> Unit = {}) {
        buttons[key] = button
        button.isChecked = prefs.getBoolean(key, false)
        button.setOnCheckedChangeListener { _, checked ->
            if (!refreshing) {
                prefs.edit { putBoolean(key, checked) }
                onChange(checked)
            }
        }
    }

    fun refresh() {
        refreshing = true
        try {
            for ((key, button) in buttons) button.isChecked = prefs.getBoolean(key, false)
        } finally {
            refreshing = false
        }
    }
}
