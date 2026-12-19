package com.example

import com.example.browser.UserAgentProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentProviderTest {

    @Test
    fun `desktop UA reuses runtime Chrome version and never spoofs Apple`() {
        val sampleRuntimeUa =
            "Mozilla/5.0 (Linux; Android 15; SM-A217F Build/AP3A) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/135.0.7049.38 Mobile Safari/537.36"

        val desktopUa = UserAgentProvider.buildDesktopUserAgent(sampleRuntimeUa)

        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.7049.38 Safari/537.36",
            desktopUa
        )
        assertFalse(desktopUa.contains("Mobile"))
        assertFalse(desktopUa.contains("Macintosh"))
        assertFalse(desktopUa.contains("iPhone"))
        assertFalse(desktopUa.contains("iPad"))
    }

    @Test
    fun `desktop UA falls back cleanly when Chrome token is missing`() {
        val unusualUa = "Mozilla/5.0 (Linux; Android 15; GenericDevice; wv) CustomEngine/1.0 Mobile"
        val desktopUa = UserAgentProvider.buildDesktopUserAgent(unusualUa)

        assertTrue(desktopUa.contains("X11; Linux x86_64"))
        assertFalse(desktopUa.contains("; wv"))
        assertFalse(desktopUa.contains("Mobile"))
    }
}
