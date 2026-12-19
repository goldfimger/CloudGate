package com.example.browser

/**
 * Theme preference options supported by CloudGate.
 */
enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * Categorized recoverable error states displayed over the WebView when a page cannot load safely.
 */
enum class BrowserErrorType {
    OFFLINE,
    NETWORK,
    SSL_ERROR,
    SAFE_BROWSING,
    RENDERER_CRASH_LOOP
}

/**
 * Snapshot of the browser chrome, active tab count, and recovery state observed by
 * [com.example.MainActivity].
 */
data class BrowserUiState(
    val currentUrl: String = AppleHostPolicy.HOME_URL,
    val displayHost: String = "icloud.com",
    val pageTitle: String = "",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isSecureConnection: Boolean = true,
    val isFullscreen: Boolean = false,
    val tabCount: Int = 1,
    val errorType: BrowserErrorType? = null,
    val errorDetail: String? = null,
    val rendererRecoveryCount: Int = 0,
    val activeDownloadCount: Int = 0
)
