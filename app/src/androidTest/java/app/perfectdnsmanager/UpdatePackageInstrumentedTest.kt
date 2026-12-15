package app.perfectdnsmanager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.perfectdnsmanager.data.UpdateChannel
import app.perfectdnsmanager.service.UpdateManager
import app.perfectdnsmanager.service.UpdateManager.UpdateProblem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
@RunWith(AndroidJUnit4::class)
class UpdatePackageInstrumentedTest {
    @Test fun onlyAcceptsRequestedChannelAndTrustedPackage() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = UpdateManager(ctx)
        val current = UpdateChannel.entries.single { it.channel == BuildConfig.PDM_CHANNEL }
        val version = BuildConfig.VERSION_NAME.removeSuffix("-local")
        for (target in UpdateChannel.entries) {
            assertEquals(if (target == current) null else UpdateProblem.CHANNEL, manager.verifyUpdate(File(ctx.applicationInfo.sourceDir), target, version))
        }
        assertEquals(UpdateProblem.VERSION, manager.verifyUpdate(File(ctx.applicationInfo.sourceDir), current, "1.0.0"))
        assertEquals(UpdateProblem.UNREADABLE, manager.verifyUpdate(File(ctx.cacheDir, "missing.apk"), current, version))
        // The instrumentation APK is signed with the same test key under another package.
        val other = File(InstrumentationRegistry.getInstrumentation().context.applicationInfo.sourceDir)
        assertEquals(UpdateProblem.CHANNEL, manager.verifyUpdate(other, current, version))
        InstrumentationRegistry.getArguments().getString("foreignEditionApk")?.let {
            assertTrue(File(it).isFile)
            assertNotNull(manager.verifyUpdate(File(it), current, version))
        }
    }

    @Test fun verifiesBothChannelFixturesAndRejectsOtherSigners() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = File(ctx.cacheDir, "channels")
        org.junit.Assume.assumeTrue(fixtures.isDirectory)
        fun version(file: File) = requireNotNull(ctx.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.versionName).removeSuffix("-local")
        val manager = UpdateManager(ctx)
        for (target in UpdateChannel.entries) {
            val file = File(fixtures, target.channel + ".apk")
            assertTrue(file.isFile)
            for (expected in UpdateChannel.entries) assertEquals(if (expected == target) null else UpdateProblem.CHANNEL, manager.verifyUpdate(file, expected, version(file)))
        }
        val untrusted = File(fixtures, "untrusted.apk")
        assertTrue(untrusted.isFile)
        assertEquals(UpdateProblem.SIGNATURE, manager.verifyUpdate(untrusted, UpdateChannel.STABLE, version(untrusted)))
    }
}
