package com.example.browser

import android.content.Context
import android.webkit.WebSettings

/**
 * Builds Mobile and Desktop User-Agent strings dynamically from the device's
 * installed Android System WebView runtime.
 *
 * - Mobile Mode returns `null` so WebView uses its unmodified native User-Agent
 *   (ensuring full alignment with Chromium Client Hints).
 * - Desktop Mode extracts the real Chromium version from the runtime default UA
 *   and presents a Linux Chrome desktop string — never hardcoding an obsolete
 *   version and never spoofing an Apple/macOS/Safari device.
 */
object UserAgentProvider {

    private val CHROME_VERSION_REGEX = Regex("Chrome/([0-9]+(?:\\.[0-9]+)*)")

    fun resolveUserAgent(context: Context, isDesktopMode: Boolean): String? {
        if (!isDesktopMode) return null
        val defaultUa = try {
            WebSettings.getDefaultUserAgent(context)
        } catch (_: Exception) {
            return null
        }
        return buildDesktopUserAgent(defaultUa)
    }

    /**
     * Pure helper to convert a runtime Android WebView User-Agent into a matching
     * desktop Linux Chrome User-Agent using the same real Chromium version.
     */
    internal fun buildDesktopUserAgent(defaultUserAgent: String): String {
        val chromeMatch = CHROME_VERSION_REGEX.find(defaultUserAgent)?.groupValues?.getOrNull(1)
        return if (!chromeMatch.isNullOrBlank()) {
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeMatch Safari/537.36"
        } else {
            defaultUserAgent
                .replace("; wv", "")
                .replace("Mobile ", "")
                .replace(" Mobile", "")
                .replace(Regex("Android [^;)]+"), "X11; Linux x86_64")
        }
    }
}
