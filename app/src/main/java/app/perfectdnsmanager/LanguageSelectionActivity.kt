package app.perfectdnsmanager

import androidx.core.content.edit
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import app.perfectdnsmanager.util.LocaleHelper

class LanguageSelectionActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }

    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("prefs", MODE_PRIVATE)
        val language = prefs.getString("language", null)
        val forceShow = intent.getBooleanExtra("FORCE_SHOW", false)

        // Si langue déjà choisie et pas forcé (ex: depuis Settings), aller directement au MainActivity
        if (language != null && !forceShow) {
            startMainActivity()
            return
        }

        setContentView(R.layout.activity_language_selection)

        AppLanguage.entries.forEach { language ->
            findViewById<Button>(language.button).apply {
                // Flag sequences and some scripts are missing from older TV fonts.
                val name = language.readableName(paint, text.toString())
                text = getString(R.string.language_choice, language.marker(paint), name)
                setOnClickListener { saveLanguageAndStart(language.code) }
            }
        }
        findViewById<Button>(R.id.btnFrancais).requestFocus()
    }

    private fun saveLanguageAndStart(langCode: String) {
        prefs.edit {
            putString("language", langCode)
            putBoolean("language_change_pending", true)
        }
        startMainActivity()
    }

    private fun startMainActivity() {
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }
}
