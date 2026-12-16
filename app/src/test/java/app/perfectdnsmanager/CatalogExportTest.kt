package app.perfectdnsmanager

import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.data.ProfileCatalog
import com.google.gson.GsonBuilder
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Export the evaluated presets, including generated DoH3 variants, for the website. */
class CatalogExportTest {
    @Test fun exportEvaluatedCatalog() {
        val profiles = DnsProfile.getDefaultPresets()
        assertEquals(profiles.size, profiles.distinctBy { it.id }.size)
        assertTrue(profiles.none { it.isCustom || ProfileCatalog.isRetiredPreset(it) })
        assertTrue(profiles.count { it.type == DnsType.DOH3 } > 1)
        val export = mapOf(
            "version" to BuildConfig.VERSION_NAME.removeSuffix("-local"),
            "profiles" to profiles.map {
                mapOf("providerName" to it.providerName, "name" to it.name, "primary" to it.primary,
                    "secondary" to it.secondary, "primaryV6" to it.primaryV6, "secondaryV6" to it.secondaryV6,
                    "operatorOnly" to it.isOperatorDns, "type" to it.type.name, "adblock" to it.isAdblock)
            }
        )
        val target = File("build/outputs/catalog/${BuildConfig.BUILD_TYPE}/android-catalog.json")
        requireNotNull(target.parentFile).mkdirs()
        target.writeText(GsonBuilder().setPrettyPrinting().create().toJson(export) + "\n")
    }
}
