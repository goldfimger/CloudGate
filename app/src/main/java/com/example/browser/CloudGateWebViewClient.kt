package com.example.browser

import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.webkit.SafeBrowsingResponseCompat
import androidx.webkit.WebResourceErrorCompat
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewFeature

/**
 * Hardened [WebViewClientCompat] enforcing HTTPS-only navigation, Apple/iCloud
 * hostname allowlisting, fail-closed SSL error handling, Safe Browsing responses,
 * and graceful WebView renderer termination recovery.
 */
class CloudGateWebViewClient(
    private val callbacks: Callbacks
) : WebViewClientCompat() {

    interface Callbacks {
        fun onPageStarted(url: String, canGoBack: Boolean, canGoForward: Boolean)
        fun onPageFinished(url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean)
        fun onExternalHttpsLink(url: String)
        fun onExternalMailto(url: String)
        fun onInsecureHttpBlocked()
        fun onUnsupportedSchemeBlocked()
        fun onMainFrameError(errorType: BrowserErrorType, detail: String?)
        fun onRenderProcessGone(view: WebView, didCrash: Boolean): Boolean
        fun isNetworkConnected(): Boolean
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url?.toString()
        // Only apply top-level validation to main frame navigations; subframes like
        // Apple's embedded auth iframes are validated by HTTPS + mixed-content policy.
        if (!request.isForMainFrame) {
            return if (url != null && url.startsWith("http://", ignoreCase = true)) {
                callbacks.onInsecureHttpBlocked()
                true
            } else {
                false
            }
        }
        return handleTopLevelUrl(url)
    }

    private fun handleTopLevelUrl(url: String?): Boolean {
        return when (AppleHostPolicy.classifyNavigation(url)) {
            AppleHostPolicy.NavigationDecision.ALLOW_IN_APP -> false
            AppleHostPolicy.NavigationDecision.EXTERNAL_HTTPS -> {
                if (!url.isNullOrBlank()) callbacks.onExternalHttpsLink(url)
                true
            }
            AppleHostPolicy.NavigationDecision.EXTERNAL_MAILTO -> {
                if (!url.isNullOrBlank()) callbacks.onExternalMailto(url)
                true
            }
            AppleHostPolicy.NavigationDecision.BLOCK_INSECURE_HTTP -> {
                callbacks.onInsecureHttpBlocked()
                true
            }
            AppleHostPolicy.NavigationDecision.BLOCK_UNSUPPORTED -> {
                callbacks.onUnsupportedSchemeBlocked()
                true
            }
        }
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (!url.isNullOrBlank()) {
            callbacks.onPageStarted(url, view.canGoBack(), view.canGoForward())
        }
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        if (!url.isNullOrBlank()) {
            callbacks.onPageFinished(url, view.title, view.canGoBack(), view.canGoForward())
        }
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceErrorCompat
    ) {
        if (!request.isForMainFrame) return
        val description = if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_DESCRIPTION)) {
            error.description?.toString()
        } else {
            null
        }
        val type = if (!callbacks.isNetworkConnected()) {
            BrowserErrorType.OFFLINE
        } else {
            BrowserErrorType.NETWORK
        }
        callbacks.onMainFrameError(type, description)
    }

    /**
     * Never ignore SSL certificate errors. Always cancel the request and show a
     * recoverable warning identifying only the host (never sensitive URL queries).
     */
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        val host = AppleHostPolicy.safeHostForDisplay(error.url)
        callbacks.onMainFrameError(BrowserErrorType.SSL_ERROR, host)
    }

    override fun onSafeBrowsingHit(
        view: WebView,
        request: WebResourceRequest,
        threatType: Int,
        callback: SafeBrowsingResponseCompat
    ) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_RESPONSE_BACK_TO_SAFETY)) {
            callback.backToSafety(true)
        }
        val host = AppleHostPolicy.safeHostForDisplay(request.url?.toString())
        callbacks.onMainFrameError(BrowserErrorType.SAFE_BROWSING, host)
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        return callbacks.onRenderProcessGone(view, detail.didCrash())
    }
}
