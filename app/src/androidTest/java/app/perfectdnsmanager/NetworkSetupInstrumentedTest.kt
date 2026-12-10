package app.perfectdnsmanager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class NetworkSetupInstrumentedTest {
    @Test fun prepareDisposableEmulator() {
        assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        val inst=InstrumentationRegistry.getInstrumentation(); val ctx=inst.targetContext
        fun shell(cmd:String) { ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() } }
        ctx.getSharedPreferences("prefs",0).edit().clear().commit()
        shell("settings put global private_dns_mode off")
        if(Build.VERSION.SDK_INT>=23) shell("appops set ${ctx.packageName} ACTIVATE_VPN allow")
        VpnService.prepare(ctx)?.let { consent ->
            val activity=inst.startActivitySync(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            try {
                inst.runOnMainSync { activity.startActivityForResult(consent,991) }
                val until=SystemClock.elapsedRealtime()+30000
                while(VpnService.prepare(ctx)!=null && SystemClock.elapsedRealtime()<until) {
                    val root=inst.uiAutomation.rootInActiveWindow
                    if(root?.packageName?.toString()=="com.android.vpndialogs") {
                        fun visit(node:android.view.accessibility.AccessibilityNodeInfo) {
                            if(node.isCheckable&&!node.isChecked)node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                            for(i in 0 until node.childCount)node.getChild(i)?.let(::visit)
                        }
                        visit(root)
                        root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull{it.isEnabled}
                            ?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    }
                    SystemClock.sleep(100)
                }
                assertNull(VpnService.prepare(ctx))
            } finally { inst.runOnMainSync {activity.finish()} }
        }
        assertNull(VpnService.prepare(ctx))
    }
}
