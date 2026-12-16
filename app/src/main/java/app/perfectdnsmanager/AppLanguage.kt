package app.perfectdnsmanager

import android.graphics.Paint
import android.os.Build
import androidx.annotation.IdRes
import androidx.core.graphics.PaintCompat
import java.util.Locale

/** Keep the selector, startup locale and toolbar in sync. */
internal enum class AppLanguage(val code: String, @get:IdRes val button: Int, private val flag: String) {
    FRENCH("fr", R.id.btnFrancais, "🇫🇷"),
    ENGLISH("en", R.id.btnEnglish, "🇬🇧"),
    SPANISH("es", R.id.btnEspanol, "🇪🇸"),
    ITALIAN("it", R.id.btnItaliano, "🇮🇹"),
    PORTUGUESE("pt", R.id.btnPortugues, "🇧🇷"),
    RUSSIAN("ru", R.id.btnRussian, "🇷🇺"),
    CHINESE("zh", R.id.btnChinese, "🇨🇳"),
    ARABIC("ar", R.id.btnArabic, "🇸🇦"),
    HINDI("hi", R.id.btnHindi, "🇮🇳"),
    BENGALI("bn", R.id.btnBengali, "🇧🇩"),
    JAPANESE("ja", R.id.btnJapanese, "🇯🇵"),
    GERMAN("de", R.id.btnDeutsch, "🇩🇪");

    // Before API 23 a pair of regional indicators can be mistaken for one flag.
    fun marker(paint: Paint): String =
        if (Build.VERSION.SDK_INT >= 23 && paint.hasGlyph(flag)) flag else code.uppercase(Locale.ROOT)

    fun readableName(paint: Paint, nativeName: String): String =
        if (nativeName.all { !it.isLetter() || PaintCompat.hasGlyph(paint, it.toString()) }) nativeName
        else Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)

    companion object {
        fun forCode(code: String): AppLanguage = entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}
