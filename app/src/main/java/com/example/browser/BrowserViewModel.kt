package com.example.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Holds lightweight UI state for the single-activity browser shell.
 * Keeps no reference to Activity, Context, or WebView to prevent leaks.
 */
class BrowserViewModel : androidx.lifecycle.ViewModel() {

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    fun setInitialMode(isDesktopMode: Boolean) {
        _uiState.update { it.copy(isDesktopMode = isDesktopMode) }
    }

    fun onPageStarted(url: String, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update {
            it.copy(
                currentUrl = url,
                displayHost = AppleHostPolicy.safeHostForDisplay(url),
                isSecureConnection = url.startsWith("https://", ignoreCase = true),
                isLoading = true,
                progress = 10,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                errorType = null,
                errorDetail = null
            )
        }
    }

    fun onPageFinished(url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update {
            it.copy(
                currentUrl = url,
                displayHost = AppleHostPolicy.safeHostForDisplay(url),
                pageTitle = title?.trim().orEmpty(),
                isSecureConnection = url.startsWith("https://", ignoreCase = true),
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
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
        _uiState.update { it.copy(pageTitle = title?.trim().orEmpty()) }
    }

    fun onNavigationHistoryUpdated(canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { it.copy(canGoBack = canGoBack, canGoForward = canGoForward) }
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
}
