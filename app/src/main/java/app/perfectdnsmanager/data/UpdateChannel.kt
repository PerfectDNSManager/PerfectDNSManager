package app.perfectdnsmanager.data

import android.content.SharedPreferences
import app.perfectdnsmanager.BuildConfig

/** A channel selects a release feed, never a different application. */
enum class UpdateChannel(val channel: String, val path: String, val asset: String) {
    STABLE("stable", "latest", "latest.apk"),
    BETA("beta", "tags/latest-beta", "PerfectDNSManager-latest-beta.apk");

    fun version(tag: String, body: String, prerelease: Boolean, draft: Boolean): String? {
        if (draft || prerelease != (this == BETA)) return null
        return when (this) {
            STABLE -> tag.removePrefix("v").takeIf { STABLE_VERSION.matches(it) }
            BETA -> if (tag == "latest-beta") BETA_VERSION.find(body)?.groupValues?.get(1) else null
        }
    }

    fun accepts(packageName: String, marker: String?, channel: String?, debug: Boolean) =
        packageName == (if (debug) "app.perfectdnsmanager.design" else "app.perfectdnsmanager") &&
            marker == "lite" && this.channel == channel

    companion object {
        const val BETA_PREF = "beta_updates_enabled"
        private val STABLE_VERSION = Regex("""\d+\.\d+\.\d+""")
        private val BETA_VERSION = Regex("""Build actuel\s*:\s*\**\s*v?(\d+\.\d+\.\d+-beta\.\d+)(?=\*|\s|$)""")
        fun betaEnabled(prefs: SharedPreferences) = prefs.getBoolean(BETA_PREF, BuildConfig.PDM_CHANNEL == "beta")
    }
}
