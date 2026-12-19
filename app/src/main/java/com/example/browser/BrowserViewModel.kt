package com.example.browser

import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Holds lightweight UI state and hibernated multi-tab state for the single-activity
 * browser shell. Retains no reference to Activity, Context, or WebView to prevent leaks.
 */
class BrowserViewModel : androidx.lifecycle.ViewModel() {

    private var tabStore = TabStore()

    private val _uiState = MutableStateFlow(BrowserUiState(tabCount = tabStore.count))
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    val tabs: List<BrowserTab>
        get() = tabStore.tabs

    val activeTab: BrowserTab
        get() = tabStore.activeTab

    val tabCount: Int
        get() = tabStore.count

    val canAddTab: Boolean
        get() = tabStore.canAddTab

    fun setInitialMode(isDesktopMode: Boolean) {
        _uiState.update { it.copy(isDesktopMode = isDesktopMode) }
    }

    fun onPageStarted(url: String, canGoBack: Boolean, canGoForward: Boolean) {
        val host = AppleHostPolicy.safeHostForDisplay(url)
        tabStore = tabStore.updateActiveTab {
            it.copy(
                url = if (AppleHostPolicy.isAllowedHttpsUrl(url)) url else it.url,
                displayHost = host,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        _uiState.update {
            it.copy(
                currentUrl = url,
                displayHost = host,
                isSecureConnection = url.startsWith("https://", ignoreCase = true),
                isLoading = true,
                progress = 10,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                tabCount = tabStore.count,
                errorType = null,
                errorDetail = null
            )
        }
    }

    fun onPageFinished(url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        val host = AppleHostPolicy.safeHostForDisplay(url)
        val cleanTitle = title?.trim().orEmpty()
        tabStore = tabStore.updateActiveTab {
            it.copy(
                url = if (AppleHostPolicy.isAllowedHttpsUrl(url)) url else it.url,
                title = cleanTitle,
                displayHost = host,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        _uiState.update {
            it.copy(
                currentUrl = url,
                displayHost = host,
                pageTitle = cleanTitle,
                isSecureConnection = url.startsWith("https://", ignoreCase = true),
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                tabCount = tabStore.count
            )
        }
    }

    fun onProgressChanged(progress: Int) {
        _uiState.update {
            val loading = progress in 1..99
            it.copy(progress = progress.coerceIn(0, 100), isLoading = loading)
        }
    }

    fun onTitleChanged(title: String?) {
        val cleanTitle = title?.trim().orEmpty()
        tabStore = tabStore.updateActiveTab { it.copy(title = cleanTitle) }
        _uiState.update { it.copy(pageTitle = cleanTitle) }
    }

    fun saveActiveTabState(
        savedState: Bundle?,
        currentUrl: String?,
        title: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        tabStore = tabStore.updateActiveTab { existing ->
            val resolvedUrl = currentUrl?.takeIf { AppleHostPolicy.isAllowedHttpsUrl(it) } ?: existing.url
            existing.copy(
                url = resolvedUrl,
                displayHost = AppleHostPolicy.safeHostForDisplay(resolvedUrl),
                title = title?.trim().orEmpty().ifBlank { existing.title },
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                savedState = savedState
            )
        }
    }

    fun createNewTab(initialUrl: String = AppleHostPolicy.HOME_URL): BrowserTab? {
        val (nextStore, created) = tabStore.addTab(initialUrl)
        tabStore = nextStore
        if (created != null) {
            syncActiveTabToUi()
        }
        return created
    }

    fun selectTab(tabId: String): BrowserTab {
        tabStore = tabStore.selectTab(tabId)
        syncActiveTabToUi()
        return tabStore.activeTab
    }

    fun closeTab(tabId: String): BrowserTab {
        tabStore = tabStore.closeTab(tabId)
        syncActiveTabToUi()
        return tabStore.activeTab
    }

    fun closeOtherTabs(): BrowserTab {
        tabStore = tabStore.closeOtherTabs()
        syncActiveTabToUi()
        return tabStore.activeTab
    }

    fun resetTabsToHome(): BrowserTab {
        tabStore = TabStore()
        syncActiveTabToUi()
        return tabStore.activeTab
    }

    fun clearAllTabSavedStates() {
        tabStore = tabStore.clearAllSavedStates()
    }

    fun onDesktopModeChanged(isDesktopMode: Boolean) {
        _uiState.update { it.copy(isDesktopMode = isDesktopMode) }
    }

    fun onFullscreenChanged(isFullscreen: Boolean) {
        _uiState.update { it.copy(isFullscreen = isFullscreen) }
    }

    fun onError(type: BrowserErrorType, detail: String? = null) {
        _uiState.update {
            it.copy(
                isLoading = false,
                progress = 0,
                errorType = type,
                errorDetail = detail
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorType = null, errorDetail = null) }
    }

    fun incrementRendererRecoveryCount(): Int {
        var next = 0
        _uiState.update {
            next = it.rendererRecoveryCount + 1
            it.copy(rendererRecoveryCount = next)
        }
        return next
    }

    fun onActiveDownloadCountChanged(count: Int) {
        _uiState.update { it.copy(activeDownloadCount = count.coerceAtLeast(0)) }
    }

    private fun syncActiveTabToUi() {
        val active = tabStore.activeTab
        _uiState.update {
            it.copy(
                currentUrl = active.url,
                displayHost = active.displayHost,
                pageTitle = active.title,
                isSecureConnection = active.url.startsWith("https://", ignoreCase = true),
                canGoBack = active.canGoBack,
                canGoForward = active.canGoForward,
                isLoading = false,
                progress = 0,
                errorType = null,
                errorDetail = null,
                tabCount = tabStore.count
            )
        }
    }
}
