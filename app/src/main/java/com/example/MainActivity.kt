package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.browser.AppleHostPolicy
import com.example.browser.BrowserErrorType
import com.example.browser.BrowserPreferences
import com.example.browser.BrowserTab
import com.example.browser.BrowserUiState
import com.example.browser.BrowserViewModel
import com.example.browser.CloudGateWebChromeClient
import com.example.browser.CloudGateWebViewClient
import com.example.browser.TabStore
import com.example.browser.ThemeMode
import com.example.browser.WebViewConfigurator
import com.example.databinding.ActivityMainBinding
import com.example.downloads.DownloadController
import com.example.downloads.DownloadHistoryStore
import com.example.downloads.DownloadRecord
import com.example.downloads.DownloadsBottomSheet
import com.example.ui.InsetsHelper
import com.example.ui.SettingsBottomSheet
import com.example.ui.TabsBottomSheet
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Single-activity fullscreen Android Views shell hosting one live Android System WebView
 * pointed at https://www.icloud.com/, with all controls docked cleanly at the bottom
 * and memory-smart hibernated multi-tab support.
 *
 * Designed for low memory overhead on 3 GB RAM devices (e.g., Samsung SM-A217F / Exynos 850):
 * - Strictly one live WebView instance is kept in memory at any time.
 * - Inactive tabs hibernate to a [Bundle] via `WebView.saveState`.
 * - Handles renderer process termination safely via `onRenderProcessGone`.
 * - Never injects JavaScript bridges or intercepts Apple credentials.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var preferences: BrowserPreferences
    private lateinit var downloadController: DownloadController
    private val viewModel: BrowserViewModel by viewModels()

    private var webView: WebView? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var pendingLegacyDownload: DownloadController.PendingDownload? = null

    private var pendingRendererRecovery = false
    private var consecutiveRendererCrashes = 0
    private var lastLoadedUrl: String = AppleHostPolicy.HOME_URL

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback ?: return@registerForActivityResult
        filePathCallback = null
        val uris = extractChosenUris(result.resultCode, result.data)
        callback.onReceiveValue(uris)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Downloads work regardless of notification grant */ }

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingLegacyDownload
        pendingLegacyDownload = null
        if (granted && pending != null) {
            downloadController.enqueueDownload(pending)
        } else if (!granted) {
            showMessage(getString(R.string.download_storage_perm_needed))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        preferences = BrowserPreferences(this)
        viewModel.setInitialMode(preferences.isDesktopMode)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        InsetsHelper.applyBottomBarInsets(binding.bottomBar)
        InsetsHelper.applyCleanTopFullscreen(window)

        downloadController = DownloadController(
            context = this,
            preferences = preferences,
            historyStore = DownloadHistoryStore(this),
            listener = object : DownloadController.Listener {
                override fun onDownloadMessage(message: String) = showMessage(message)

                override fun onDownloadHistoryUpdated(records: List<DownloadRecord>, activeCount: Int) {
                    viewModel.onActiveDownloadCountChanged(activeCount)
                }

                override fun onRequestNotificationPermission() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                override fun onRequestLegacyStoragePermission(pending: DownloadController.PendingDownload) {
                    pendingLegacyDownload = pending
                    legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }
        )

        setupBottomBarAndActions()
        setupBackNavigation()
        observeUiState()

        val activeTab = viewModel.activeTab
        val savedWebState = activeTab.savedState ?: savedInstanceState?.getBundle(KEY_WEBVIEW_STATE)
        lastLoadedUrl = activeTab.url.takeIf { AppleHostPolicy.isAllowedHttpsUrl(it) }
            ?: savedInstanceState?.getString(KEY_LAST_URL)?.takeIf { AppleHostPolicy.isAllowedHttpsUrl(it) }
            ?: AppleHostPolicy.HOME_URL

        createAndAttachWebView(restoreState = savedWebState, initialUrl = lastLoadedUrl)

        if (!preferences.disclaimerAccepted) {
            showDisclaimerDialog(markAccepted = true)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (fullscreenView != null) {
                InsetsHelper.setImmersiveFullscreen(window, enabled = true)
            } else {
                InsetsHelper.applyCleanTopFullscreen(window)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        downloadController.registerReceiver()
        if (pendingRendererRecovery) {
            pendingRendererRecovery = false
            recoverWebView()
        } else {
            webView?.onResume()
        }
    }

    override fun onPause() {
        webView?.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onStop() {
        downloadController.unregisterReceiver()
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Persist cookies gently without wiping login sessions; drop hibernated bundles under severe pressure.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            CookieManager.getInstance().flush()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            viewModel.clearAllTabSavedStates()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val snapshot = captureCurrentWebViewState()
        viewModel.saveActiveTabState(
            savedState = snapshot,
            currentUrl = webView?.url ?: lastLoadedUrl,
            title = webView?.title,
            canGoBack = webView?.canGoBack() ?: false,
            canGoForward = webView?.canGoForward() ?: false
        )
        outState.putString(KEY_LAST_URL, lastLoadedUrl)
        if (snapshot != null) {
            outState.putBundle(KEY_WEBVIEW_STATE, snapshot)
        }
    }

    override fun onDestroy() {
        exitFullscreenIfActive()
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        destroyCurrentWebView()
        downloadController.unregisterReceiver()
        super.onDestroy()
    }

    private fun createAndAttachWebView(
        restoreState: Bundle? = null,
        initialUrl: String = AppleHostPolicy.HOME_URL
    ) {
        destroyCurrentWebView()
        lastLoadedUrl = initialUrl.takeIf { AppleHostPolicy.isAllowedHttpsUrl(it) } ?: AppleHostPolicy.HOME_URL

        val newWebView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
        }

        WebViewConfigurator.configure(this, newWebView, preferences.isDesktopMode)

        newWebView.webViewClient = CloudGateWebViewClient(object : CloudGateWebViewClient.Callbacks {
            override fun onPageStarted(url: String, canGoBack: Boolean, canGoForward: Boolean) {
                if (AppleHostPolicy.isAllowedHttpsUrl(url)) {
                    lastLoadedUrl = url
                }
                viewModel.onPageStarted(url, canGoBack, canGoForward)
            }

            override fun onPageFinished(
                url: String,
                title: String?,
                canGoBack: Boolean,
                canGoForward: Boolean
            ) {
                if (AppleHostPolicy.isAllowedHttpsUrl(url)) {
                    lastLoadedUrl = url
                }
                consecutiveRendererCrashes = 0
                viewModel.onPageFinished(url, title, canGoBack, canGoForward)
            }

            override fun onExternalHttpsLink(url: String) = confirmExternalLink(url)

            override fun onExternalMailto(url: String) = launchMailto(url)

            override fun onInsecureHttpBlocked() {
                showMessage(getString(R.string.blocked_insecure_http))
            }

            override fun onUnsupportedSchemeBlocked() {
                showMessage(getString(R.string.blocked_unsupported_scheme))
            }

            override fun onMainFrameError(errorType: BrowserErrorType, detail: String?) {
                viewModel.onError(errorType, detail)
            }

            override fun onRenderProcessGone(view: WebView, didCrash: Boolean): Boolean {
                if (view === webView) {
                    destroyCurrentWebView()
                } else {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.destroy()
                }
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    recoverWebView()
                } else {
                    pendingRendererRecovery = true
                }
                return true
            }

            override fun isNetworkConnected(): Boolean = hasNetworkConnection()
        })

        newWebView.webChromeClient = CloudGateWebChromeClient(object : CloudGateWebChromeClient.Callbacks {
            override fun onProgressChanged(progress: Int) {
                viewModel.onProgressChanged(progress)
            }

            override fun onTitleChanged(title: String?) {
                viewModel.onTitleChanged(title)
            }

            override fun onShowFileChooser(
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                return launchFileChooser(fileChooserParams)
            }

            override fun onEnterFullscreen(view: View, customViewCallback: WebChromeClient.CustomViewCallback) {
                enterFullscreen(view, customViewCallback)
            }

            override fun onExitFullscreen() {
                exitFullscreenIfActive()
            }

            override fun onPopupUrlResolved(url: String) {
                handlePopupNavigation(url)
            }
        })

        newWebView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val currentPageUrl = newWebView.url
            downloadController.enqueueDownload(
                DownloadController.PendingDownload(
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    referer = currentPageUrl
                )
            )
        }

        binding.webViewContainer.addView(newWebView)
        webView = newWebView

        if (restoreState != null && !restoreState.isEmpty) {
            val restored = newWebView.restoreState(restoreState)
            if (restored == null) {
                newWebView.loadUrl(lastLoadedUrl)
            }
        } else {
            newWebView.loadUrl(lastLoadedUrl)
        }
    }

    private fun captureCurrentWebViewState(): Bundle? {
        val current = webView ?: return null
        return try {
            val bundle = Bundle()
            current.saveState(bundle)
            bundle.takeUnless { it.isEmpty }
        } catch (_: Exception) {
            null
        }
    }

    private fun hibernateActiveTab() {
        val current = webView
        viewModel.saveActiveTabState(
            savedState = captureCurrentWebViewState(),
            currentUrl = current?.url ?: lastLoadedUrl,
            title = current?.title,
            canGoBack = current?.canGoBack() ?: false,
            canGoForward = current?.canGoForward() ?: false
        )
    }

    private fun activateTab(tab: BrowserTab) {
        consecutiveRendererCrashes = 0
        createAndAttachWebView(restoreState = tab.savedState, initialUrl = tab.url)
    }

    private fun destroyCurrentWebView() {
        val current = webView ?: return
        webView = null
        current.stopLoading()
        binding.webViewContainer.removeView(current)
        current.destroy()
    }

    private fun recoverWebView() {
        val totalRecoveries = viewModel.incrementRendererRecoveryCount()
        consecutiveRendererCrashes++
        if (consecutiveRendererCrashes > MAX_CONSECUTIVE_CRASHES) {
            viewModel.onError(
                BrowserErrorType.RENDERER_CRASH_LOOP,
                "Recoveries: $totalRecoveries"
            )
            return
        }
        showMessage(getString(R.string.renderer_recovered_toast))
        createAndAttachWebView(restoreState = null, initialUrl = lastLoadedUrl)
    }

    private fun setupBottomBarAndActions() {
        binding.btnBack.setOnClickListener {
            if (viewModel.uiState.value.errorType != null) {
                viewModel.clearError()
            }
            webView?.takeIf { it.canGoBack() }?.goBack()
        }

        binding.btnForward.setOnClickListener {
            webView?.takeIf { it.canGoForward() }?.goForward()
        }

        binding.btnReloadStop.setOnClickListener {
            val current = webView
            if (current == null) {
                consecutiveRendererCrashes = 0
                createAndAttachWebView(initialUrl = lastLoadedUrl)
            } else if (viewModel.uiState.value.isLoading) {
                current.stopLoading()
                viewModel.onProgressChanged(0)
            } else {
                viewModel.clearError()
                current.reload()
            }
        }

        binding.btnTabs.setOnClickListener {
            hibernateActiveTab()
            openTabsSheet()
        }

        binding.btnDownloads.setOnClickListener {
            openDownloadsSheet()
        }

        binding.btnHome.setOnClickListener {
            navigateHome()
        }

        binding.btnSettings.setOnClickListener {
            openSettingsSheet()
        }

        binding.btnShare.setOnClickListener {
            shareCurrentLink()
        }

        binding.btnDesktopToggle.setOnClickListener {
            toggleDesktopMode(!preferences.isDesktopMode)
        }

        binding.minimalUrlText.setOnClickListener {
            showConnectionInfoDialog()
        }

        binding.btnErrorRetry.setOnClickListener {
            viewModel.clearError()
            consecutiveRendererCrashes = 0
            val current = webView
            if (current == null) {
                createAndAttachWebView(initialUrl = lastLoadedUrl)
            } else {
                current.loadUrl(lastLoadedUrl)
            }
        }

        binding.btnErrorHome.setOnClickListener {
            navigateHome()
        }

        binding.btnErrorDiagnostics.setOnClickListener {
            openSettingsSheet()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    fullscreenView != null -> exitFullscreenIfActive()
                    viewModel.uiState.value.errorType != null && webView?.canGoBack() == true -> {
                        viewModel.clearError()
                        webView?.goBack()
                    }
                    webView?.canGoBack() == true -> webView?.goBack()
                    viewModel.tabCount > 1 -> {
                        val closingId = viewModel.activeTab.id
                        val nextTab = viewModel.closeTab(closingId)
                        activateTab(nextTab)
                        showMessage(getString(R.string.tabs_closed))
                    }
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun observeUiState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { renderState(it) }
            }
        }
    }

    private fun renderState(state: BrowserUiState) {
        // Minimal plain-text URL line (no box, no icons, no extra clutter)
        binding.minimalUrlText.text = if (state.isDesktopMode) {
            "${state.displayHost} • ${getString(R.string.status_desktop_short)}"
        } else {
            state.displayHost
        }

        binding.tabCountBadge.text = state.tabCount.toString()
        binding.btnTabs.contentDescription = getString(R.string.cd_tabs, state.tabCount)

        val desktopTint = if (state.isDesktopMode) R.color.cg_primary else R.color.cg_text_primary
        binding.btnDesktopToggle.setIconTintResource(desktopTint)

        binding.btnBack.isEnabled = state.canGoBack
        binding.btnBack.alpha = if (state.canGoBack) 1f else 0.35f
        binding.btnForward.isEnabled = state.canGoForward
        binding.btnForward.alpha = if (state.canGoForward) 1f else 0.35f

        binding.btnReloadStop.setIconResource(if (state.isLoading) R.drawable.ic_close else R.drawable.ic_refresh)
        binding.btnReloadStop.contentDescription = getString(
            if (state.isLoading) R.string.cd_stop else R.string.cd_reload
        )

        if (state.isLoading) {
            binding.loadingProgress.visibility = View.VISIBLE
            binding.loadingProgress.setProgressCompat(state.progress, true)
        } else {
            binding.loadingProgress.visibility = View.INVISIBLE
        }

        binding.downloadActiveDot.visibility =
            if (state.activeDownloadCount > 0) View.VISIBLE else View.GONE

        renderErrorOverlay(state.errorType, state.errorDetail)
    }

    private fun renderErrorOverlay(errorType: BrowserErrorType?, detail: String?) {
        if (errorType == null) {
            binding.errorOverlay.visibility = View.GONE
            binding.webViewContainer.visibility = View.VISIBLE
            return
        }
        binding.webViewContainer.visibility = View.INVISIBLE
        binding.errorOverlay.visibility = View.VISIBLE

        val (iconRes, titleRes, bodyRes) = when (errorType) {
            BrowserErrorType.OFFLINE -> Triple(
                R.drawable.ic_cloud_off,
                R.string.error_title_offline,
                R.string.error_body_offline
            )
            BrowserErrorType.NETWORK -> Triple(
                R.drawable.ic_cloud_off,
                R.string.error_title_network,
                R.string.error_body_network
            )
            BrowserErrorType.SSL_ERROR -> Triple(
                R.drawable.ic_shield_alert,
                R.string.error_title_ssl,
                R.string.error_body_ssl
            )
            BrowserErrorType.SAFE_BROWSING -> Triple(
                R.drawable.ic_shield_alert,
                R.string.error_title_safe_browsing,
                R.string.error_body_safe_browsing
            )
            BrowserErrorType.RENDERER_CRASH_LOOP -> Triple(
                R.drawable.ic_shield_alert,
                R.string.error_title_renderer,
                R.string.error_body_renderer
            )
        }
        binding.errorIcon.setImageResource(iconRes)
        binding.errorTitle.setText(titleRes)
        binding.errorBody.setText(bodyRes)
        if (!detail.isNullOrBlank()) {
            binding.errorDetail.text = detail
            binding.errorDetail.visibility = View.VISIBLE
        } else {
            binding.errorDetail.visibility = View.GONE
        }
    }

    private fun openTabsSheet() {
        TabsBottomSheet.show(
            context = this,
            callbacks = object : TabsBottomSheet.Callbacks {
                override fun getTabs(): List<BrowserTab> = viewModel.tabs

                override fun onSelectTab(tabId: String) {
                    if (tabId == viewModel.activeTab.id) return
                    val target = viewModel.selectTab(tabId)
                    activateTab(target)
                }

                override fun onNewTab() {
                    openNewTab(AppleHostPolicy.HOME_URL)
                }

                override fun onCloseTab(tabId: String) {
                    val wasActive = tabId == viewModel.activeTab.id
                    val nextActive = viewModel.closeTab(tabId)
                    if (wasActive) {
                        activateTab(nextActive)
                    }
                }

                override fun onCloseOtherTabs() {
                    viewModel.closeOtherTabs()
                }
            }
        )
    }

    private fun openNewTab(url: String) {
        if (!viewModel.canAddTab) {
            showMessage(getString(R.string.tabs_limit_reached, TabStore.MAX_TABS))
            return
        }
        hibernateActiveTab()
        val created = viewModel.createNewTab(url) ?: return
        activateTab(created)
    }

    private fun navigateHome() {
        viewModel.clearError()
        consecutiveRendererCrashes = 0
        lastLoadedUrl = AppleHostPolicy.HOME_URL
        val current = webView
        if (current == null) {
            createAndAttachWebView(initialUrl = AppleHostPolicy.HOME_URL)
        } else {
            current.loadUrl(AppleHostPolicy.HOME_URL)
        }
    }

    private fun toggleDesktopMode(enabled: Boolean) {
        preferences.isDesktopMode = enabled
        viewModel.onDesktopModeChanged(enabled)
        webView?.let {
            WebViewConfigurator.applyDesktopMode(this, it, enabled)
            it.reload()
        }
        showMessage(
            getString(
                if (enabled) R.string.mode_switched_desktop else R.string.mode_switched_mobile
            )
        )
    }

    private fun applyThemeMode(mode: ThemeMode) {
        hibernateActiveTab()
        preferences.themeMode = mode
        AppCompatDelegate.setDefaultNightMode(
            when (mode) {
                ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            }
        )
    }

    private fun openDownloadsSheet() {
        DownloadsBottomSheet.show(
            context = this,
            useSubfolder = preferences.useDownloadSubfolder,
            downloadController = downloadController,
            onMessage = ::showMessage
        )
    }

    private fun openSettingsSheet() {
        SettingsBottomSheet.show(
            context = this,
            preferences = preferences,
            downloadCount = downloadController.getHistory().size,
            rendererRecoveryCount = viewModel.uiState.value.rendererRecoveryCount,
            callbacks = object : SettingsBottomSheet.Callbacks {
                override fun onDesktopModeToggled(enabled: Boolean) = toggleDesktopMode(enabled)
                override fun onThemeModeSelected(mode: ThemeMode) = applyThemeMode(mode)
                override fun onDownloadSubfolderToggled(enabled: Boolean) {
                    preferences.useDownloadSubfolder = enabled
                }
                override fun onOpenDownloadsRequested() = openDownloadsSheet()
                override fun onClearCacheRequested() {
                    webView?.clearCache(true)
                    showMessage(getString(R.string.settings_cache_cleared))
                }
                override fun onClearCookiesConfirmed() {
                    clearSessionData()
                }
                override fun onShowDisclaimerRequested() = showDisclaimerDialog(markAccepted = false)
            }
        )
    }

    private fun clearSessionData() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies {
            cookieManager.flush()
        }
        WebStorage.getInstance().deleteAllData()
        val freshTab = viewModel.resetTabsToHome()
        destroyCurrentWebView()
        createAndAttachWebView(restoreState = null, initialUrl = freshTab.url)
        showMessage(getString(R.string.settings_cookies_cleared))
    }

    private fun handlePopupNavigation(url: String) {
        when (AppleHostPolicy.classifyNavigation(url)) {
            AppleHostPolicy.NavigationDecision.ALLOW_IN_APP -> {
                if (viewModel.canAddTab) {
                    openNewTab(url)
                    showMessage(getString(R.string.tabs_opened_new))
                } else {
                    webView?.loadUrl(url)
                    showMessage(getString(R.string.popup_blocked_notice))
                }
            }
            AppleHostPolicy.NavigationDecision.EXTERNAL_HTTPS -> confirmExternalLink(url)
            AppleHostPolicy.NavigationDecision.EXTERNAL_MAILTO -> launchMailto(url)
            AppleHostPolicy.NavigationDecision.BLOCK_INSECURE_HTTP ->
                showMessage(getString(R.string.blocked_insecure_http))
            AppleHostPolicy.NavigationDecision.BLOCK_UNSUPPORTED ->
                showMessage(getString(R.string.blocked_unsupported_scheme))
        }
    }

    private fun confirmExternalLink(url: String) {
        val safePreview = AppleHostPolicy.redactUrlForDisplay(url)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.external_link_title)
            .setMessage(getString(R.string.external_link_message, safePreview))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_open_browser) { _, _ ->
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    showMessage(getString(R.string.no_external_app))
                }
            }
            .show()
    }

    private fun launchMailto(url: String) {
        try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(url))
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            showMessage(getString(R.string.no_external_app))
        }
    }

    private fun shareCurrentLink() {
        val safeUrl = viewModel.uiState.value.currentUrl
            .takeIf { AppleHostPolicy.isValidHttpsUrl(it) }
            ?: AppleHostPolicy.HOME_URL
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, safeUrl)
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_link_chooser)))
    }

    private fun showConnectionInfoDialog() {
        val state = viewModel.uiState.value
        val modeLabel = getString(
            if (state.isDesktopMode) R.string.status_desktop_short else R.string.status_mobile_short
        )
        val message = buildString {
            appendLine("Host: ${state.displayHost}")
            appendLine("Connection: ${if (state.isSecureConnection) "HTTPS (verified)" else "Blocked non-HTTPS"}")
            appendLine("Mode: $modeLabel")
            appendLine("Tabs open: ${state.tabCount}/${TabStore.MAX_TABS}")
            appendLine()
            append(getString(R.string.disclaimer_short))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cd_security_indicator)
            .setMessage(message)
            .setPositiveButton(R.string.action_got_it, null)
            .setNeutralButton(R.string.settings_title) { _, _ -> openSettingsSheet() }
            .show()
    }

    private fun showDisclaimerDialog(markAccepted: Boolean) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.disclaimer_title)
            .setMessage(R.string.disclaimer_body)
            .setCancelable(!markAccepted)
            .setPositiveButton(R.string.action_got_it) { _, _ ->
                if (markAccepted) {
                    preferences.disclaimerAccepted = true
                }
            }
            .show()
    }

    private fun launchFileChooser(params: WebChromeClient.FileChooserParams): Boolean {
        val baseIntent = try {
            params.createIntent()
        } catch (_: Exception) {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
        }
        if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
            baseIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        val acceptedTypes = params.acceptTypes
            ?.filter { it.isNotBlank() }
            ?.toTypedArray()
        if (!acceptedTypes.isNullOrEmpty()) {
            if (acceptedTypes.size == 1) {
                baseIntent.type = acceptedTypes[0]
            } else {
                baseIntent.type = "*/*"
                baseIntent.putExtra(Intent.EXTRA_MIME_TYPES, acceptedTypes)
            }
        }

        return try {
            fileChooserLauncher.launch(baseIntent)
            true
        } catch (_: ActivityNotFoundException) {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            showMessage(getString(R.string.no_file_picker))
            false
        }
    }

    private fun extractChosenUris(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != RESULT_OK || data == null) return null
        val clipData = data.clipData
        if (clipData != null && clipData.itemCount > 0) {
            return Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
        }
        val singleUri = data.data
        return if (singleUri != null) arrayOf(singleUri) else null
    }

    @SuppressLint("SourceLockedOrientationActivity")
    private fun enterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreenView != null) {
            callback.onCustomViewHidden()
            return
        }
        fullscreenView = view
        fullscreenCallback = callback
        binding.browserChromeRoot.visibility = View.GONE
        binding.fullscreenContainer.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        binding.fullscreenContainer.visibility = View.VISIBLE
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        InsetsHelper.setImmersiveFullscreen(window, enabled = true)
        viewModel.onFullscreenChanged(true)
    }

    private fun exitFullscreenIfActive() {
        val view = fullscreenView ?: return
        binding.fullscreenContainer.removeView(view)
        binding.fullscreenContainer.visibility = View.GONE
        binding.browserChromeRoot.visibility = View.VISIBLE
        fullscreenView = null
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        InsetsHelper.setImmersiveFullscreen(window, enabled = false)
        viewModel.onFullscreenChanged(false)
    }

    private fun hasNetworkConnection(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun showMessage(message: String) {
        Snackbar.make(binding.rootContainer, message, Snackbar.LENGTH_SHORT)
            .setAnchorView(binding.bottomBar)
            .show()
    }

    companion object {
        private const val KEY_WEBVIEW_STATE = "webview_state"
        private const val KEY_LAST_URL = "last_url"
        private const val MAX_CONSECUTIVE_CRASHES = 3
    }
}
