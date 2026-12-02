package app.perfectdnsmanager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.perfectdnsmanager.data.AppVariant
import app.perfectdnsmanager.service.UpdateManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
@RunWith(AndroidJUnit4::class)
class FourVariantsInstrumentedTest {
    @Test fun explicitInstallAcceptsOnlyTheRequestedVariantAndTrustedSignature() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = UpdateManager(ctx)
        val verify = UpdateManager::class.java.getDeclaredMethod("verifyVariantApk",File::class.java,AppVariant::class.java).apply { isAccessible=true }
        val self = UpdateManager::class.java.getDeclaredMethod("verifyApkSignature",File::class.java).apply { isAccessible=true }
        val current = AppVariant(BuildConfig.PDM_EDITION,BuildConfig.PDM_CHANNEL)
        for (edition in listOf("lite","advanced")) for (channel in listOf("stable","beta")) {
            val variant = AppVariant(edition,channel)
            val apk = File(ctx.cacheDir,"variants/$edition-$channel.apk")
            assertTrue("Fixture missing: $apk",apk.isFile)
            assertEquals(true,verify.invoke(manager,apk,variant))
            assertEquals(variant==current,self.invoke(manager,apk))
            assertEquals(false,verify.invoke(manager,apk,AppVariant(edition,if(channel=="beta")"stable" else "beta")))
        }
        val untrusted = File(ctx.cacheDir,"variants/untrusted.apk")
        assertTrue(untrusted.isFile)
        assertEquals(false,verify.invoke(manager,untrusted,AppVariant("lite","stable")))
    }
}
