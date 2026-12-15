package app.perfectdnsmanager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.perfectdnsmanager.data.UpdateChannel
import app.perfectdnsmanager.service.UpdateManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
@RunWith(AndroidJUnit4::class)
class UpdatePackageInstrumentedTest {
    @Test fun onlyAcceptsRequestedChannelAndTrustedPackage() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = UpdateManager(ctx)
        val verify = UpdateManager::class.java.getDeclaredMethod("verifyApkSignature",File::class.java,UpdateChannel::class.java, String::class.java).apply { isAccessible=true }
        val current = UpdateChannel.entries.single { it.channel == BuildConfig.PDM_CHANNEL }
        val version = BuildConfig.VERSION_NAME.removeSuffix("-local")
        for (target in UpdateChannel.entries) {
            assertEquals(target == current, verify.invoke(manager, File(ctx.applicationInfo.sourceDir), target, version))
            assertEquals(false, verify.invoke(manager, File(ctx.applicationInfo.sourceDir), target, "1.0.0"))
        }
        // The instrumentation APK is signed with the same test key under another package.
        val other = File(InstrumentationRegistry.getInstrumentation().context.applicationInfo.sourceDir)
        assertEquals(false, verify.invoke(manager, other, current, version))
        InstrumentationRegistry.getArguments().getString("foreignEditionApk")?.let {
            assertTrue(File(it).isFile)
            assertEquals(false, verify.invoke(manager, File(it), current, version))
        }
    }

    @Test fun verifiesBothChannelFixturesAndRejectsOtherSigners() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = File(ctx.cacheDir, "channels")
        org.junit.Assume.assumeTrue(fixtures.isDirectory)
        fun version(file: File) = requireNotNull(ctx.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.versionName).removeSuffix("-local")
        val manager = UpdateManager(ctx)
        val verify = UpdateManager::class.java.getDeclaredMethod("verifyApkSignature", File::class.java, UpdateChannel::class.java, String::class.java).apply { isAccessible = true }
        for (target in UpdateChannel.entries) {
            val file = File(fixtures, target.channel + ".apk")
            assertTrue(file.isFile)
            for (expected in UpdateChannel.entries) assertEquals(expected == target, verify.invoke(manager, file, expected, version(file)))
        }
        val untrusted = File(fixtures, "untrusted.apk")
        assertTrue(untrusted.isFile)
        assertEquals(false, verify.invoke(manager, untrusted, UpdateChannel.STABLE, version(untrusted)))
    }
}
