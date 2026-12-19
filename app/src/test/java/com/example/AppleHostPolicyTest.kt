package com.example

import com.example.browser.AppleHostPolicy
import com.example.browser.AppleHostPolicy.NavigationDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleHostPolicyTest {

    @Test
    fun `allows core iCloud and Apple authentication HTTPS hosts`() {
        val allowed = listOf(
            "https://www.icloud.com/",
            "https://icloud.com",
            "https://www.icloud.com.cn/",
            "https://idmsa.apple.com/appleauth/auth/signin",
            "https://appleid.apple.com/account",
            "https://gsa.apple.com/",
            "https://iforgot.apple.com/",
            "https://cvws.icloud-content.com/B/sample",
            "https://gateway.icloud.com/",
            "https://p12-ckdatabasews.icloud.com/",
            "https://api.apple-cloudkit.com/",
            "https://www.cdn-apple.com/asset.js",
            "https://is1-ssl.mzstatic.com/image.png",
            "https://www.icloud.com./"
        )
        allowed.forEach { url ->
            assertEquals("Expected ALLOW_IN_APP for $url", NavigationDecision.ALLOW_IN_APP, AppleHostPolicy.classifyNavigation(url))
            assertTrue("Expected isAllowedHttpsUrl=true for $url", AppleHostPolicy.isAllowedHttpsUrl(url))
        }
    }

    @Test
    fun `rejects spoofed hostnames and authority confusion attacks`() {
        val spoofed = listOf(
            "https://evil-icloud.com/",
            "https://icloud.com.evil.example/",
            "https://idmsa.apple.com.attacker.net/",
            "https://icloud.com@evil.example/",
            "https://www.icloud.com\\@evil.example/"
        )
        spoofed.forEach { url ->
            assertFalse("Must never allow spoofed URL in-app: $url", AppleHostPolicy.isAllowedHttpsUrl(url))
        }
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation("https://icloud.com@evil.example/"))
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation("https://www.icloud.com\\@evil.example/"))
        assertEquals(NavigationDecision.EXTERNAL_HTTPS, AppleHostPolicy.classifyNavigation("https://icloud.com.evil.example/"))
        assertEquals(NavigationDecision.EXTERNAL_HTTPS, AppleHostPolicy.classifyNavigation("https://evil-icloud.com/"))
    }

    @Test
    fun `blocks insecure HTTP and unsafe schemes`() {
        assertEquals(NavigationDecision.BLOCK_INSECURE_HTTP, AppleHostPolicy.classifyNavigation("http://www.icloud.com/"))
        assertEquals(NavigationDecision.BLOCK_INSECURE_HTTP, AppleHostPolicy.classifyNavigation("HTTP://example.com/"))
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation("javascript:alert(1)"))
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation("file:///etc/passwd"))
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation("content://media/external/images/1"))
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation("data:text/html,<h1>hi</h1>"))
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation("intent://scan/#Intent;end"))
        assertEquals(NavigationDecision.BLOCK_UNSUPPORTED, AppleHostPolicy.classifyNavigation(""))
        assertEquals(NavigationDecision.EXTERNAL_MAILTO, AppleHostPolicy.classifyNavigation("mailto:test@example.com"))
    }

    @Test
    fun `redacts query strings and tokens for display`() {
        val sensitive = "https://idmsa.apple.com/appleauth/auth/signin?state=SECRET_TOKEN&code=123456#frag"
        assertEquals("idmsa.apple.com", AppleHostPolicy.safeHostForDisplay(sensitive))
        assertEquals("https://idmsa.apple.com", AppleHostPolicy.redactUrlForDisplay(sensitive))
    }
}
