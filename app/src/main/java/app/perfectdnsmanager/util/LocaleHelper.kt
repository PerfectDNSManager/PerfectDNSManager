package app.perfectdnsmanager.util

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

object LocaleHelper {

    fun applyLocale(context: Context): Context {
        val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        val langCode = prefs.getString("language", null) ?: return context

        val locale = when (langCode) {
            "zh" -> Locale.forLanguageTag("zh-CN")
            "pt" -> Locale.forLanguageTag("pt-BR")
            else -> Locale.forLanguageTag(langCode)
        }
        Locale.setDefault(locale)

        val config = Configuration(context.resources.configuration)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocale(locale)
            context.createConfigurationContext(config)
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
            @Suppress("DEPRECATION")
            context.resources.updateConfiguration(config, context.resources.displayMetrics)
            context
        }
    }
}
