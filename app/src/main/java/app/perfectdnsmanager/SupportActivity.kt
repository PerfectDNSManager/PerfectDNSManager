package app.perfectdnsmanager

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import app.perfectdnsmanager.util.LocaleHelper

/** The website owns the donation form; the app only hosts it and links phones to it. */
class SupportActivity : PdmActivity() {
    private var web: WebView? = null
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }
    private fun openBrowser(uri: Uri) {
        if (uri.scheme == "https") runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_support)
        val base = BuildConfig.PDM_BASE_URL.toUri()
        val page = base.buildUpon().path("/support.html")
            .appendQueryParameter("tv", if ((resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) "1" else "0")
            .appendQueryParameter("lang", (androidx.core.os.ConfigurationCompat.getLocales(resources.configuration)[0]?.language ?: "en")).build()
        findViewById<Button>(R.id.btnBack).apply { setOnClickListener { finish() }; requestFocus() }
        findViewById<TextView>(R.id.supportPageUrl).text = page.buildUpon().clearQuery().build().toString().removePrefix("https://")
        findViewById<ImageButton>(R.id.supportPageQr).apply {
            setImageResource(if (base.host == "beta.perfectdnsmanager.app") R.drawable.qr_support_beta else R.drawable.qr_support_stable)
            setOnClickListener { openBrowser(page) }
        }
        // Some TV firmware omits WebView. The QR/browser link remains available there.
        val browser = runCatching { WebView(this) }.getOrNull() ?: return
        web = browser
        browser.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true // Favorites stay local to the trusted donation origin.
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser, false)
        browser.webViewClient = object : WebViewClient() {
            private fun sameOrigin(uri: Uri) = uri.scheme == "https" && uri.host == base.host &&
                uri.port == base.port && uri.userInfo == null

            @Deprecated("Required for WebView on API 21–23")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                val uri = url.toUri()
                if (sameOrigin(uri)) return false
                // The old overload provides no indication of user interaction.
                if (url == "https://sideshift.ai/legal") openBrowser(uri)
                return true
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (sameOrigin(uri)) return false
                if (request.isForMainFrame && request.hasGesture()) openBrowser(uri)
                return true
            }
        }
        findViewById<FrameLayout>(R.id.supportWebContainer).addView(browser,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        browser.loadUrl(page.buildUpon().appendQueryParameter("embed", "1").build().toString())
    }
    override fun onPause() {
        web?.onPause()
        super.onPause()
    }
    override fun onResume() {
        super.onResume()
        web?.onResume()
    }
    override fun onDestroy() {
        web?.let { (it.parent as? FrameLayout)?.removeView(it); it.stopLoading(); it.destroy() }
        web = null
        super.onDestroy()
    }
}
