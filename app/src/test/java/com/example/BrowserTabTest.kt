package com.example

import com.example.browser.AppleHostPolicy
import com.example.browser.TabStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserTabTest {

    @Test
    fun `starts with single active iCloud tab`() {
        val store = TabStore()
        assertEquals(1, store.count)
        assertEquals(AppleHostPolicy.HOME_URL, store.activeTab.url)
        assertTrue(store.activeTab.isActive)
    }

    @Test
    fun `adds and switches tabs while keeping only one active`() {
        val initial = TabStore()
        val (afterAdd, created) = initial.addTab("https://idmsa.apple.com/")
        assertNotNull(created)
        assertEquals(2, afterAdd.count)
        assertEquals(created!!.id, afterAdd.activeTabId)
        assertEquals(1, afterAdd.tabs.count { it.isActive })

        val firstId = initial.activeTabId
        val switchedBack = afterAdd.selectTab(firstId)
        assertEquals(firstId, switchedBack.activeTabId)
        assertEquals(1, switchedBack.tabs.count { it.isActive })
    }

    @Test
    fun `enforces max tab limit and rejects non-Apple URLs`() {
        var store = TabStore()
        repeat(TabStore.MAX_TABS - 1) {
            val (next, tab) = store.addTab("https://www.icloud.com/")
            assertNotNull(tab)
            store = next
        }
        assertEquals(TabStore.MAX_TABS, store.count)
        val (_, overflow) = store.addTab("https://www.icloud.com/")
        assertNull(overflow)

        val (withFallback, created) = TabStore().addTab("http://evil.example/")
        assertNotNull(created)
        assertEquals(AppleHostPolicy.HOME_URL, withFallback.activeTab.url)
    }

    @Test
    fun `closing active tab activates neighbor and closing last resets to home`() {
        var store = TabStore()
        val firstId = store.activeTabId
        val (s2, second) = store.addTab("https://www.icloud.com/mail")
        store = s2
        val (s3, _) = store.addTab("https://www.icloud.com/photos")
        store = s3

        // Close active (3rd) -> falls back to 2nd
        store = store.closeTab(store.activeTabId)
        assertEquals(2, store.count)
        assertEquals(second!!.id, store.activeTabId)

        // Close other tabs keeps only active
        store = store.closeOtherTabs()
        assertEquals(1, store.count)
        assertEquals(second.id, store.activeTabId)

        // Closing the final remaining tab opens a fresh iCloud home tab
        store = store.closeTab(second.id)
        assertEquals(1, store.count)
        assertEquals(AppleHostPolicy.HOME_URL, store.activeTab.url)
        assertTrue(store.activeTabId != firstId)
    }
}
