package app.perfectdnsmanager

import android.content.Intent
import android.os.Build
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WindowInsetsInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun installedAppTargetsAndroid16() {
        assertEquals(36, instrumentation.targetContext.applicationInfo.targetSdkVersion)
    }

    @Test fun barsCutoutAndKeyboardDoNotOverlapOrAccumulate() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        val intent = Intent(instrumentation.targetContext, DnsPrefilterActivity::class.java)
        ActivityScenario.launch<DnsPrefilterActivity>(intent).use { scenario ->
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val frame = activity.findViewById<ViewGroup>(android.R.id.content)
                val original = checkNotNull(ViewCompat.getRootWindowInsets(frame))
                val bars = WindowInsetsCompat.Type.systemBars()
                val cutout = WindowInsetsCompat.Type.displayCutout()
                val ime = WindowInsetsCompat.Type.ime()
                val bounds = original.getInsets(bars or cutout or ime)
                val location = IntArray(2)
                val screen = frame.getChildAt(0)
                screen.getLocationInWindow(location)
                assertTrue(location[0] >= bounds.left && location[1] >= bounds.top)
                assertTrue(location[0] + screen.width <= frame.rootView.width - bounds.right)
                assertTrue(location[1] + screen.height <= frame.rootView.height - bounds.bottom)

                fun dispatch(keyboardHeight: Int) {
                    val simulated = WindowInsetsCompat.Builder()
                        .setInsets(bars, Insets.of(0, 27, 0, 48))
                        .setInsets(cutout, Insets.of(42, 18, 12, 0))
                        .setInsets(ime, Insets.of(0, 0, 0, keyboardHeight))
                        .build()
                    ViewCompat.dispatchApplyWindowInsets(frame, simulated)
                    assertEquals(42, frame.paddingLeft)
                    assertEquals(27, frame.paddingTop)
                    assertEquals(12, frame.paddingRight)
                    assertEquals(maxOf(48, keyboardHeight), frame.paddingBottom)
                }
                try {
                    dispatch(0)
                    dispatch(210)
                    dispatch(210)
                    dispatch(0)
                } finally {
                    ViewCompat.dispatchApplyWindowInsets(frame, original)
                }
            }
        }
    }
}
