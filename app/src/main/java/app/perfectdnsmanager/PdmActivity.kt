package app.perfectdnsmanager

import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Keep the window background edge-to-edge and the screen controls inside the usable area. */
abstract class PdmActivity : AppCompatActivity() {
    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        // Older versions already fit the window. Applying insets again shrinks the TV layout.
        if (Build.VERSION.SDK_INT < 35) return

        // Pad AppCompat's content frame, not the individual XML or programmatic layouts.
        val frame = requireNotNull(findViewById<View>(android.R.id.content))
        val left = frame.paddingLeft
        val top = frame.paddingTop
        val right = frame.paddingRight
        val bottom = frame.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(frame) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(left + safe.left, top + safe.top, right + safe.right, bottom + safe.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(frame)
    }
}
