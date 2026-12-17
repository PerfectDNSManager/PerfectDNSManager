package app.perfectdnsmanager

import androidx.core.content.edit
import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import app.perfectdnsmanager.data.DnsPrefilterRepository
import app.perfectdnsmanager.data.UpdateChannel
import org.conscrypt.Conscrypt
import java.security.Security

class PdmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The optional native worker has no UI/TLS provider or shared-preference
        // initialization. SharedPreferences must have only the main-process writer.
        val processName = if (android.os.Build.VERSION.SDK_INT >= 28) getProcessName() else runCatching {
            java.io.File("/proc/self/cmdline").inputStream().use { input ->
                val bytes=ByteArray(256); val size=input.read(bytes)
                if (size>0) String(bytes,0,size,Charsets.UTF_8).substringBefore('\u0000') else ""
            }
        }.getOrDefault("")
        if (processName == "$packageName:antidpi") return
        // Agent15 must use Android algorithm names for RSA-PSS TLS signatures.
        // Configure before any QUIC handshake; certificate validation stays enabled.
        tech.kwik.agent15.env.PlatformMapping.usePlatformMapping(
            tech.kwik.agent15.env.PlatformMapping.Platform.Android)

        val prefs = getSharedPreferences("prefs", Context.MODE_PRIVATE)
        app.perfectdnsmanager.data.Ipv6Settings.initialize(prefs)
        // Keep explicit channel choices when a stable build replaces a beta.
        if (!prefs.contains(UpdateChannel.BETA_PREF)) {
            prefs.edit { putBoolean(UpdateChannel.BETA_PREF, UpdateChannel.betaEnabled(prefs)) }
        }
        // Lite ignored these keys. Do not revive dormant features after an upgrade.
        if (!prefs.getBoolean("unified_settings_v1", false)) {
            prefs.edit {
                putBoolean("unified_settings_v1", true)
                if (!prefs.getBoolean("advanced_features_enabled", false)) {
                    remove("antidpi_enabled")
                    remove("show_unbound_dns")
                    remove(DnsPrefilterRepository.PREFIX + "enabled")
                }
            }
        }
        // Conscrypt en provider TLS par défaut. Requis pour
        // exportKeyingMaterial() utilisé par le pairing ADB Android 11+
        // (SPAKE2 dérive son secret depuis le code 6-chiffres + keying
        // material du handshake TLS).
        try { Security.insertProviderAt(Conscrypt.newProvider(), 1) } catch (_: Throwable) {}
        app.perfectdnsmanager.util.DnsTls.initialize(this)
        app.perfectdnsmanager.util.PhysicalNetworks.initialize(this)
        try {
            // Première installation : forcer dark. Les utilisateurs existants (avec
            // la clé déjà présente, même valeur "system") gardent leur préférence.
            val mode = if (prefs.contains("theme_mode")) {
                prefs.getString("theme_mode", "dark") ?: "dark"
            } else {
                prefs.edit { putString("theme_mode", "dark") }
                "dark"
            }
            applyThemeMode(mode)
        } catch (_: Throwable) {
            // Never crash startup on theme init
        }
    }

    companion object {
        fun applyThemeMode(mode: String) {
            AppCompatDelegate.setDefaultNightMode(
                when (mode) {
                    "light" -> AppCompatDelegate.MODE_NIGHT_NO
                    "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
            )
        }
    }
}
