package app.perfectdnsmanager

import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import app.perfectdnsmanager.data.ConfigValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun PdmActivity.showListLimit(max: Int) =
    Toast.makeText(this, getString(R.string.list_limit, max), Toast.LENGTH_LONG).show()

/** Serialize writes in ProfileManager, then refresh only the originating screen. */
internal fun <T : Any> PdmActivity.editProfile(write: () -> T?, onSaved: (T) -> Unit) {
    lifecycleScope.launch {
        val result = withContext(Dispatchers.IO) { write() }
        if (isFinishing || isDestroyed) return@launch
        if (result == null) showListLimit(ConfigValidation.MAX_PERSONAL_PROFILES) else onSaved(result)
    }
}
