package com.example.browser

import java.net.URI
import java.util.Locale

/**
 * Strict navigation and hostname allowlist policy for CloudGate.
 *
 * Pure Kotlin (no Android framework dependencies) so it can be unit-tested thoroughly.
 * Enforces HTTPS-only top-level navigation and restricts in-app browsing to official
 * Apple and iCloud web/authentication/media domains.
 */
object AppleHostPolicy {

    const val HOME_URL = "https://www.icloud.com/"

    /**
     * Exact domains allowed along with their dot-separated subdomains.
     * Covers iCloud services, regional iCloud China, Apple Account sign-in,
     * two-factor auth, password recovery, CloudKit APIs, and Apple static assets.
     */
    private val ALLOWED_BASE_DOMAINS: Set<String> = setOf(
        "icloud.com",
        "icloud.com.cn",
        "apple.com",
        "apple.com.cn",
        "apple-cloudkit.com",
        "icloud-content.com",
        "cdn-apple.com",
        "mzstatic.com",
        "aaplimg.com"
    )

    enum class NavigationDecision {
        ALLOW_IN_APP,
        EXTERNAL_HTTPS,
        EXTERNAL_MAILTO,
        BLOCK_INSECURE_HTTP,
        BLOCK_UNSUPPORTED
    }

    /**
     * Evaluates a target URL string and determines how CloudGate should handle it.
     * Rejects malformed URIs, userinfo authority tricks (e.g., icloud.com@evil.com),
     * backslashes, and non-HTTPS web schemes.
     */
    fun classifyNavigation(rawUrl: String?): NavigationDecision {
        if (rawUrl.isNullOrBlank()) return NavigationDecision.BLOCK_UNSUPPORTED
        val trimmed = rawUrl.trim()

        // Reject backslashes before parsing to prevent browser/URI parser differentials.
        if (trimmed.contains('\\')) return NavigationDecision.BLOCK_UNSUPPORTED

        val uri = parseSafeUri(trimmed) ?: return NavigationDecision.BLOCK_UNSUPPORTED
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return NavigationDecision.BLOCK_UNSUPPORTED

        return when (scheme) {
            "https" -> {
                if (!uri.rawUserInfo.isNullOrEmpty()) {
                    return NavigationDecision.BLOCK_UNSUPPORTED
                }
                val host = normalizeHost(uri.host) ?: return NavigationDecision.BLOCK_UNSUPPORTED
                if (isAllowedAppleHost(host)) {
                    NavigationDecision.ALLOW_IN_APP
                } else {
                    NavigationDecision.EXTERNAL_HTTPS
                }
            }
            "http" -> NavigationDecision.BLOCK_INSECURE_HTTP
            "mailto" -> NavigationDecision.EXTERNAL_MAILTO
            else -> NavigationDecision.BLOCK_UNSUPPORTED
        }
    }

    /**
     * Returns true strictly when [rawUrl] is a well-formed HTTPS URL targeting an
     * allowlisted Apple or iCloud host with no embedded userinfo.
     */
    fun isAllowedHttpsUrl(rawUrl: String?): Boolean {
        return classifyNavigation(rawUrl) == NavigationDecision.ALLOW_IN_APP
    }

    /**
     * Returns true strictly when [rawUrl] is a valid HTTPS URL (for downloads or external handoff).
     */
    fun isValidHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (trimmed.contains('\\')) return false
        val uri = parseSafeUri(trimmed) ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        return scheme == "https" && uri.rawUserInfo.isNullOrEmpty() && normalizeHost(uri.host) != null
    }

    /**
     * Checks whether a normalized host matches one of [ALLOWED_BASE_DOMAINS]
     * either exactly or as a proper dot-prefixed subdomain.
     */
    fun isAllowedAppleHost(rawHost: String?): Boolean {
        val host = normalizeHost(rawHost) ?: return false
        return ALLOWED_BASE_DOMAINS.any { domain ->
            host == domain || host.endsWith(".$domain")
        }
    }

    /**
     * Extracts a safe host name for display or logging without ever exposing
     * URL paths, query strings, fragments, tokens, or auth parameters.
     */
    fun safeHostForDisplay(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "icloud.com"
        val uri = parseSafeUri(rawUrl.trim()) ?: return "icloud.com"
        return normalizeHost(uri.host) ?: "icloud.com"
    }

    /**
     * Returns a privacy-safe URL label showing only scheme + host (strips query/fragment).
     */
    fun redactUrlForDisplay(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return HOME_URL
        val uri = parseSafeUri(rawUrl.trim()) ?: return HOME_URL
        val host = normalizeHost(uri.host) ?: return HOME_URL
        val scheme = uri.scheme?.lowercase(Locale.US) ?: "https"
        return "$scheme://$host"
    }

    private fun normalizeHost(rawHost: String?): String? {
        if (rawHost.isNullOrBlank()) return null
        val cleaned = rawHost.trim().trimEnd('.').lowercase(Locale.US)
        if (cleaned.isEmpty() || cleaned.contains(' ') || cleaned.contains('@')) return null
        return cleaned
    }

    private fun parseSafeUri(rawUrl: String): URI? {
        return try {
            URI(rawUrl)
        } catch (_: Exception) {
            null
        }
    }
}
