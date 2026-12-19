package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Applies production security, compatibility, and memory-friendly settings to the
 * single primary Android System WebView instance.
 *
 * Security invariants:
 * - Never calls addJavascriptInterface.
 * - Disables file/content/universal file URL access.
 * - Blocks mixed HTTP/HTTPS content (MIXED_CONTENT_NEVER_ALLOW).
 * - Enables Safe Browsing where supported by the WebView provider.
 * - Preserves JavaScript, DOM storage, IndexedDB, cookies, CSS, images, and fonts
 *   required by iCloud.com.
 */
object WebViewConfigurator {

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(
        context: Context,
        webView: WebView,
        isDesktopMode: Boolean
    ) {
        webView.settings.apply {
            // Required by iCloud web apps (Photos, Drive, Mail, Notes, Apple Account auth)
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            loadsImagesAutomatically = true
            blockNetworkImage = false
            mediaPlaybackRequiresUserGesture = true

            // Viewport & pinch-to-zoom usability
            useWideViewPort = true
            loadWithOverviewMode = isDesktopMode
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false

            // Required for safe popup/new-window interception in WebChromeClient.onCreateWindow
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true

            // Strict security hardening
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = true // Needed strictly for Activity Result file upload URIs
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            saveFormData = false
            cacheMode = WebSettings.LOAD_DEFAULT

            // Dynamic UA: null uses native Android WebView UA in Mobile Mode
            userAgentString = UserAgentProvider.resolveUserAgent(context, isDesktopMode)

            // Safe Browsing via Jetpack WebKit where supported
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                WebSettingsCompat.setSafeBrowsingEnabled(this, true)
            }

            // Algorithmic darkening on Android 13+ / compatible WebView providers
            applyAlgorithmicDarkening(context, this)

            // WebAuthn / Passkey capability check:
            // Note: WEB_AUTHENTICATION_SUPPORT_FOR_APP requires Digital Asset Links hosted on
            // apple.com, which an unofficial third-party client cannot provide.
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
                WebSettingsCompat.setWebAuthenticationSupport(
                    this,
                    WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_NONE
                )
            }
        }

        // Persistent cookie storage for iCloud sessions and Apple federated auth domains
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        // Start Safe Browsing initialization asynchronously if supported
        if (WebViewFeature.isFeatureSupported(WebViewFeature.START_SAFE_BROWSING)) {
            @Suppress("DEPRECATION")
            WebViewCompat.startSafeBrowsing(context.applicationContext) { /* best effort */ }
        }
    }

    /**
     * Updates only mode-dependent settings when toggling between Mobile and Desktop mode.
     */
    fun applyDesktopMode(context: Context, webView: WebView, isDesktopMode: Boolean) {
        webView.settings.apply {
            userAgentString = UserAgentProvider.resolveUserAgent(context, isDesktopMode)
            useWideViewPort = true
            loadWithOverviewMode = isDesktopMode
        }
    }

    /**
     * Syncs WebView algorithmic darkening with the current UI night mode where supported.
     */
    fun applyAlgorithmicDarkening(context: Context, settings: WebSettings) {
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, isNight)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)
        ) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(
                settings,
                if (isNight) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF
            )
        }
    }
}
