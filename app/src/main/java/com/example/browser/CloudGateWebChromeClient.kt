package com.example.browser

import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Lightweight [WebChromeClient] supporting:
 * - Page load progress and title updates.
 * - Native file uploads via Activity Result APIs.
 * - Fullscreen custom views (e.g., video playback in iCloud Photos/Drive).
 * - Safe popup/new-window interception without spawning persistent extra WebViews.
 */
class CloudGateWebChromeClient(
    private val callbacks: Callbacks
) : WebChromeClient() {

    interface Callbacks {
        fun onProgressChanged(progress: Int)
        fun onTitleChanged(title: String?)
        fun onShowFileChooser(
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams
        ): Boolean
        fun onEnterFullscreen(view: View, customViewCallback: CustomViewCallback)
        fun onExitFullscreen()
        fun onPopupUrlResolved(url: String)
    }

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        callbacks.onProgressChanged(newProgress)
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        callbacks.onTitleChanged(title)
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        if (filePathCallback == null || fileChooserParams == null) return false
        return callbacks.onShowFileChooser(filePathCallback, fileChooserParams)
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view != null && callback != null) {
            callbacks.onEnterFullscreen(view, callback)
        }
    }

    override fun onHideCustomView() {
        callbacks.onExitFullscreen()
    }

    /**
     * Handles target=_blank / window.open requests without leaving extra WebViews alive.
     * Uses a minimal disposable transport WebView purely to extract the destination URL,
     * then immediately destroys it and routes the URL through [callbacks.onPopupUrlResolved].
     */
    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        val parent = view ?: return false
        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false

        // Fast path: inspect hit test result when triggered by a direct link tap.
        val hitUrl = parent.hitTestResult.extra
        if (!hitUrl.isNullOrBlank() && AppleHostPolicy.classifyNavigation(hitUrl) !=
            AppleHostPolicy.NavigationDecision.BLOCK_UNSUPPORTED
        ) {
            callbacks.onPopupUrlResolved(hitUrl)
            return true
        }

        // Disposable one-shot transport WebView (no JS interface, destroyed immediately after URL capture).
        val helper = WebView(parent.context).apply {
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
        }
        var destroyed = false
        val cleanup = {
            if (!destroyed) {
                destroyed = true
                helper.stopLoading()
                helper.destroy()
            }
        }
        helper.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val target = request.url?.toString()
                if (!target.isNullOrBlank()) {
                    callbacks.onPopupUrlResolved(target)
                }
                view.post(cleanup)
                return true
            }
        }
        // Safety fallback so the disposable helper can never linger in memory.
        parent.postDelayed(cleanup, POPUP_HELPER_TIMEOUT_MS)

        transport.webView = helper
        resultMsg.sendToTarget()
        return true
    }

    companion object {
        private const val POPUP_HELPER_TIMEOUT_MS = 3_000L
    }
}
